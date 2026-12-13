package com.xjicloud.admin;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.core.JsonParser;
import com.xjicloud.common.ApiResponse;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.*;
import com.xjicloud.job.*;
import com.xjicloud.oss.OssStorageService;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

@RestController
@RequestMapping("/api/v1/admin/config-backup")
public class ConfigBackupController {
    private final ConfigBackupCrypto crypto;
    private final SystemConfigRepository system;
    private final CloudAccessKeyRepository keys;
    private final AutoDlTokenRepository tokens;
    private final TrainingSettingsService training;
    private final TrainingJobRepository jobs;
    private final OssStorageService oss;
    private final TransactionTemplate tx;
    private final ConfigurableEnvironment environment;
    private final RestClient manager;
    private final EciManagerProperties props;
    private final String channel;
    private final ObjectMapper json = new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
    private final Map<UUID, Ticket> previews = new HashMap<>();
    private static final Set<String> CONFIG = Set.of("oss.endpoint", "oss.eci-endpoint", "oss.autodl-endpoint",
            "oss.region", "oss.bucket", "oss.access-key", "oss.secret-key", "oss.path-style-access",
            TrainingSettingsService.KEY, AutoDlTokenService.CURRENT_CONFIG_KEY,
            OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY, EciAccessCredentialService.ECI_CURRENT_CONFIG_KEY);

    public ConfigBackupController(ConfigBackupCrypto crypto, SystemConfigRepository system, CloudAccessKeyRepository keys,
            AutoDlTokenRepository tokens, TrainingSettingsService training, TrainingJobRepository jobs, OssStorageService oss,
            PlatformTransactionManager transactions, ConfigurableEnvironment environment, RestClient eciManagerRestClient,
            EciManagerProperties props, @Value("${XJI_BACKUP_CHANNEL:}") String channel) {
        this.crypto = crypto;
        this.system = system;
        this.keys = keys;
        this.tokens = tokens;
        this.training = training;
        this.jobs = jobs;
        this.oss = oss;
        this.tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionTemplate.ISOLATION_SERIALIZABLE);
        this.environment = environment;
        this.manager = eciManagerRestClient;
        this.props = props;
        this.channel = channel;
    }

    public record Input(char[] password, byte[] file, UUID ticket) {}
    public record Preview(UUID ticket, List<String> changes, List<String> warnings, boolean deploymentChanged) {}
    private record Ticket(UUID id, byte[] fileHash, byte[] revision, Instant expires) {}
    private record Key(String accessKeyId, String secret, String label, SortedSet<CloudResource> resources) {}
    private record Manager(Map<String,String> cloud, Map<String,String> credentials) {}
    private record Change(Manager expected, Manager target) {}
    private record Archive(int version, Map<String,String> settings, Map<String,Key> keys, Map<String,String> tokens,
            Manager manager, Map<String,String> deployment) {}

    private Manager exchange(Manager before, Manager target) {
        if (channel.isBlank() || !props.hasApiKey()) throw new BusinessException("请启用双服务容器备份通道");
        try {
            var response = manager.post().uri("/api/v1/eci/config-backup")
                    .header("X-Api-Key", props.apiKey().trim()).header("X-Backup-Channel", channel)
                    .body(new Change(before, target)).retrieve().body(JsonNode.class);
            if (response != null && response.path("success").asBoolean() && response.path("data").isObject())
                return json.treeToValue(response.get("data"), Manager.class);
        } catch (Exception ex) {
            throw new BusinessException("训练管理器配置读取或应用失败，请检查服务并重新预览", HttpStatus.BAD_GATEWAY);
        }
        throw new BusinessException("训练管理器快照无效");
    }

    private Map<String,String> deployment() {
        Map<String,String> values = new TreeMap<>();
        for (String file : List.of("application-prod.yml", "eci-manager.yml")) {
            Path path = Path.of("/etc/xjicloud", file);
            try {
                if (Files.exists(path)) values.put(file, Files.readString(path));
                else if (environment.matchesProfiles("prod")) throw new BusinessException("缺少部署文件 " + file);
            } catch (java.io.IOException ex) { throw new BusinessException("无法备份 " + file); }
        }
        for (var source : environment.getPropertySources()) {
            if (!(source instanceof EnumerablePropertySource<?> enumerable)) continue;
            for (String name : enumerable.getPropertyNames()) {
                if (name.matches("(xjicloud|training|spring\\.datasource|spring\\.data\\.redis|server)\\..+")) {
                    values.put(name, environment.getProperty(name, ""));
                }
            }
        }
        environment.getSystemEnvironment().forEach((k,v) -> {
            if (k.matches("(XJICLOUD|ECI|OSS|TRAINING|SPRING_DATASOURCE|SPRING_DATA_REDIS|AUTODL)_.+"))
                values.put("env." + k, v.toString());
        });
        return values;
    }

    // Names are unique across each catalogue. Never carry source database UUIDs to a different installation.
    private Archive snapshot() {
        var settings = new TreeMap<String,String>();
        system.findAll().stream().filter(row -> CONFIG.contains(row.getConfigKey()))
                .forEach(row -> settings.put(row.getConfigKey(), row.getConfigValue()));
        var catalogue = new TreeMap<String,Key>();
        for (var key : keys.findAll()) {
            catalogue.put(key.getName(), new Key(key.getAccessKeyId(), key.getSecret(), key.getLabel(), new TreeSet<>(key.getResources())));
            for (var resource : key.getResources()) settings.replace(CloudAccessKeyService.currentConfigKey(resource), key.getId().toString(), key.getName());
        }
        var tokenMap = new TreeMap<String,String>();
        for (var token : tokens.findAll()) {
            tokenMap.put(token.getName(), token.getToken());
            settings.replace(AutoDlTokenService.CURRENT_CONFIG_KEY, token.getId().toString(), token.getName());
        }
        return new Archive(1, settings, catalogue, tokenMap, exchange(null, null), deployment());
    }

    private byte[] encode(Archive archive) {
        try { return json.writeValueAsBytes(archive); }
        catch (Exception ex) { throw new BusinessException("配置序列化失败"); }
    }

    private static byte[] hash(byte[] data) {
        try { return MessageDigest.getInstance("SHA-256").digest(data); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    @PostMapping("/export")
    public synchronized ApiResponse<byte[]> export(@RequestBody Input input) {
        try {
            return ApiResponse.ok(crypto.encrypt(encode(tx.execute(status -> snapshot())), input.password()));
        } catch (IllegalArgumentException ex) { throw new BusinessException(ex.getMessage()); }
        finally { clear(input); }
    }

    private static void clear(Input input) {
        if (input.password() != null) Arrays.fill(input.password(), '\0');
    }

    private Archive decode(Input input, List<String> warnings) {
        byte[] plain;
        try { plain = crypto.decrypt(input.file(), input.password()); }
        catch (IllegalArgumentException ex) { throw new BusinessException(ex.getMessage()); }
        finally { clear(input); }
        try {
            JsonNode root = json.readTree(plain);
            if (root.path("version").asInt() != 1) throw new BusinessException("不兼容的备份版本，支持版本 1");
            Archive a = json.treeToValue(root, Archive.class);
            if (a.settings() == null || a.keys() == null || a.tokens() == null || a.manager() == null
                    || a.manager().cloud() == null || a.manager().credentials() == null || a.deployment() == null)
                throw new BusinessException("缺少配置、凭据、训练管理器或部署分区");
            if (!CONFIG.containsAll(a.settings().keySet())) throw new BusinessException("包含不兼容的系统配置项");
            for (var entry : a.settings().entrySet()) {
                if (entry.getValue() == null || entry.getValue().length() > 2048) throw new BusinessException("配置内容无效");
            }
            for (var entry : a.keys().entrySet()) {
                Key k = entry.getValue();
                check(entry.getKey(), 128);
                check(k.accessKeyId(), 128);
                check(k.secret(), 512);
                if (k.resources().isEmpty() || (k.label() != null && k.label().length() > 128)) throw new BusinessException("密钥绑定无效");
            }
            a.tokens().forEach((name,value) -> { check(name,128); check(value,512); });
            String selected = a.settings().get(AutoDlTokenService.CURRENT_CONFIG_KEY);
            if (selected != null && !a.tokens().containsKey(selected)) throw new BusinessException("备份缺少选中的 AutoDL 凭据");
            for (var resource : CloudResource.values()) {
                String name = a.settings().get(CloudAccessKeyService.currentConfigKey(resource));
                if (name != null && (!a.keys().containsKey(name) || !a.keys().get(name).resources().contains(resource)))
                    throw new BusinessException("备份缺少已绑定的 " + resource + " 密钥");
            }
            String settings = a.settings().get(TrainingSettingsService.KEY);
            if (settings != null) {
                var node = json.readTree(settings);
                if (node.path("autodl") instanceof com.fasterxml.jackson.databind.node.ObjectNode obj && !obj.has("maxSteps")) {
                    obj.put("maxSteps", 15000);
                    warnings.add("旧配置缺少 AutoDL 步数，补为 15000");
                    a.settings().put(TrainingSettingsService.KEY, json.writeValueAsString(node));
                }
                training.validateForSave(json.treeToValue(node, TrainingSettingsService.Settings.class), training.get());
            }
            return a;
        } catch (BusinessException ex) { throw ex; }
        catch (Exception ex) { throw new BusinessException("文件字段不兼容或格式错误"); }
        finally { Arrays.fill(plain, (byte)0); }
    }

    private static void check(String value, int length) {
        if (value == null || value.isBlank() || value.length() > length) throw new BusinessException("凭据格式无效");
    }
    private static void diff(String label, Map<String,?> now, Map<String,?> next, List<String> changes, List<String> warnings) {
        next.forEach((key,value) -> {
            if (!Objects.equals(now.get(key), value)) changes.add((now.containsKey(key) ? "更新 " : "新增 ") + label + key);
        });
        now.keySet().stream().filter(key -> !next.containsKey(key)).forEach(key -> warnings.add("备份缺少，保留当前值 " + label + key));
    }

    @PostMapping("/preview")
    public synchronized ApiResponse<Preview> preview(@AuthenticationPrincipal AdminUser user, @RequestBody Input input) {
        var warnings = new ArrayList<String>();
        var changes = new ArrayList<String>();
        Archive next = decode(input, warnings);
        Archive now = tx.execute(status -> snapshot());
        diff("配置 / ", now.settings(), next.settings(), changes, warnings);
        diff("密钥 / ", now.keys(), next.keys(), changes, warnings);
        diff("AutoDL / ", now.tokens(), next.tokens(), changes, warnings);
        diff("云服务 / ", now.manager().cloud(), next.manager().cloud(), changes, warnings);
        diff("管理器 / ", now.manager().credentials(), next.manager().credentials(), changes, warnings);
        boolean external = !now.deployment().equals(next.deployment());
        if (external) {
            warnings.add("部署配置不同。只读 YAML、JWT 等启动项需使用 deploy/restore_config.py 离线恢复并重启，在线操作只合并运行配置。");
            diff("离线 / ", now.deployment(), next.deployment(), warnings, warnings);
        }
        Ticket ticket = new Ticket(UUID.randomUUID(), hash(input.file()), hash(encode(now)), Instant.now().plusSeconds(300));
        previews.put(user.getId(), ticket);
        return ApiResponse.ok(new Preview(ticket.id(), changes, warnings, external));
    }

    private static Map<String,String> merge(Map<String,String> current, Map<String,String> updates) {
        var result = new TreeMap<>(current);
        result.putAll(updates);
        return result;
    }

    @PostMapping("/restore")
    public synchronized ApiResponse<String> restore(@AuthenticationPrincipal AdminUser user, @RequestBody Input input) {
        Ticket ticket = previews.remove(user.getId());
        if (ticket == null || !ticket.id().equals(input.ticket()) || !ticket.expires().isAfter(Instant.now())
                || input.file() == null || !MessageDigest.isEqual(ticket.fileHash(), hash(input.file()))) {
            clear(input);
            throw new BusinessException("预览已失效，请重新预览", HttpStatus.CONFLICT);
        }
        Archive next = decode(input, new ArrayList<>());
        var applied = new java.util.concurrent.atomic.AtomicReference<Change>();
        try {
            tx.executeWithoutResult(status -> {
                Archive now = snapshot();
                if (!MessageDigest.isEqual(ticket.revision(), hash(encode(now))))
                    throw new BusinessException("配置已变化，请重新预览", HttpStatus.CONFLICT);
                if (jobs.hasUnfinishedTraining())
                    throw new BusinessException("存在活动任务，请结束后再恢复");
                persist(next);
                Manager old = now.manager();
                Manager target = new Manager(merge(old.cloud(), next.manager().cloud()), merge(old.credentials(), next.manager().credentials()));
                if (!old.equals(target)) {
                    applied.set(new Change(target, old));
                    if (!target.equals(exchange(old, target))) throw new BusinessException("训练管理器未确认恢复");
                }
                oss.reloadClients();
            });
        } catch (RuntimeException failure) {
            Change rollback = applied.get();
            try {
                oss.reloadClients();
                if (rollback != null && !rollback.target().equals(exchange(null,null))
                        && !rollback.target().equals(exchange(rollback.expected(), rollback.target()))) throw new IllegalStateException();
                // Removing a newly installed AK from manager storage cannot reset an already live SDK client.
                if (rollback != null && rollback.expected().credentials().containsKey("current.ECI_OPENAPI.access-key-id")
                        && !rollback.target().credentials().containsKey("current.ECI_OPENAPI.access-key-id"))
                    throw new IllegalStateException();
            } catch (RuntimeException uncertain) {
                throw new BusinessException("恢复中断，回滚未确认。请暂停训练，核查管理器与 OSS 配置并重启容器", HttpStatus.CONFLICT);
            }
            if (failure instanceof BusinessException business) throw business;
            throw new BusinessException("配置恢复失败，已回滚，请检查配置格式");
        }
        return ApiResponse.ok("已合并运行配置，保留备份中未包含的项。部署文件未改动。");
    }

    private void persist(Archive next) {
        var settings = new TreeMap<>(next.settings());
        Map<String,CloudAccessKey> keyRows = new HashMap<>();
        keys.findAll().forEach(row -> keyRows.put(row.getName(),row));
        next.keys().forEach((name,k) -> {
            CloudAccessKey row = keyRows.getOrDefault(name, new CloudAccessKey());
            row.setName(name);
            row.setLabel(k.label());
            row.setAccessKeyId(k.accessKeyId());
            row.setSecret(k.secret());
            for (CloudResource resource : row.getResources()) {
                String selected = CloudAccessKeyService.currentConfigKey(resource);
                if (!settings.containsKey(selected) && !k.resources().contains(resource)
                        && system.findById(selected).map(v -> v.getConfigValue().equals(row.getId().toString())).orElse(false))
                    throw new BusinessException("恢复将移除当前凭据绑定，请先切换凭据");
            }
            row.setResources(k.resources());
            row.setUpdatedAt(Instant.now());
            UUID id = keys.save(row).getId();
            for (var resource : k.resources()) settings.replace(CloudAccessKeyService.currentConfigKey(resource), name, id.toString());
        });
        Map<String,AutoDlToken> tokenRows = new HashMap<>();
        tokens.findAll().forEach(row -> tokenRows.put(row.getName(),row));
        next.tokens().forEach((name,value) -> {
            AutoDlToken row = tokenRows.getOrDefault(name, new AutoDlToken());
            row.setName(name);
            row.setToken(value);
            row.setUpdatedAt(Instant.now());
            settings.replace(AutoDlTokenService.CURRENT_CONFIG_KEY, name, tokens.save(row).getId().toString());
        });
        settings.forEach((name,value) -> {
            var row = system.findById(name).orElseGet(SystemConfig::new);
            row.setConfigKey(name);
            row.setConfigValue(value);
            row.setUpdatedAt(Instant.now());
            system.save(row);
        });
        system.flush();
    }
}
