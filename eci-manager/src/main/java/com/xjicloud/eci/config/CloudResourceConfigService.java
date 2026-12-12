package com.xjicloud.eci.config;

import com.xjicloud.eci.common.BusinessException;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.net.URI;
import java.time.Instant;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/** 云资源配置的来源解析、校验、持久化和当前快照入口。 */
@Service
public class CloudResourceConfigService {

    private static final String SOURCE_DATABASE = "database";
    private static final String SOURCE_ENVIRONMENT = "environment";
    private static final String SOURCE_DEFAULT = "default";
    private static final String AUTODL_BASE_URL_KEY = "ECI_AUTODL_BASE_URL";
    private static final String AUTODL_BASE_URL_PROPERTY = "eci.autodl.base-url";

    private final CloudResourceConfigRepository repository;
    private final Environment environment;
    private CloudResourceConfigSnapshot current;
    private Function<CloudResourceConfigSnapshot, PreparedProjection> runtimeProjection;

    public CloudResourceConfigService(CloudResourceConfigRepository repository, Environment environment) {
        this.repository = repository;
        this.environment = environment;
    }

    /** 配置事务、属性读取、OSS 操作和凭证热切共用这个监视器。 */
    public synchronized <T> T coordinate(Supplier<T> action) {
        return action.get();
    }

    public synchronized void coordinate(Runnable action) {
        action.run();
    }

    public synchronized void setRuntimeProjection(
            Function<CloudResourceConfigSnapshot, PreparedProjection> runtimeProjection) {
        this.runtimeProjection = runtimeProjection;
    }

    public interface PreparedProjection extends AutoCloseable {
        void apply();

        @Override
        void close();
    }

    /** 当前云资源配置的不可变快照。 */
    public synchronized CloudResourceConfigSnapshot snapshot() {
        if (current == null) {
            current = toSnapshot(parseAll());
        }
        return current;
    }

    /** 保存网络分类的覆盖值并返回新快照。 */
    @Transactional
    public synchronized CloudResourceConfigSnapshot saveNetwork(Map<String, String> updates) {
        return save(CloudResourceConfigKey.Category.NETWORK, updates);
    }

    /** 保存 OSS 分类的覆盖值并返回新快照。 */
    @Transactional
    public synchronized CloudResourceConfigSnapshot saveOss(Map<String, String> updates) {
        return save(CloudResourceConfigKey.Category.OSS, updates);
    }

    /** 保存高级分类的覆盖值并返回新快照。 */
    @Transactional
    public synchronized CloudResourceConfigSnapshot saveAdvanced(Map<String, String> updates) {
        return save(CloudResourceConfigKey.Category.ADVANCED, updates);
    }

    /** 保存 AutoDL 连接地址；该分区独立于原三类通用配置。 */
    @Transactional
    public synchronized CloudResourceConfigSnapshot saveAutodl(Map<String, String> updates) {
        for (String key : updates.keySet()) {
            if (!AUTODL_BASE_URL_KEY.equals(key)) {
                throw new BusinessException("当前分类不支持配置字段: " + key);
            }
        }
        ParsedConfig candidate = parseAll();
        if (updates.containsKey(AUTODL_BASE_URL_KEY)) {
            String value = normalizeAutodlBaseUrl(updates.get(AUTODL_BASE_URL_KEY));
            candidate = new ParsedConfig(candidate.values(), new AutodlResolved(value, SOURCE_DATABASE));
            Instant now = Instant.now();
            CloudResourceConfigEntity entity = repository.findById(AUTODL_BASE_URL_KEY)
                    .orElseGet(() -> new CloudResourceConfigEntity(AUTODL_BASE_URL_KEY, value, now));
            entity.setConfigValue(value);
            entity.setUpdatedAt(now);
            repository.save(entity);
        }
        return publishAfterCommit(toSnapshot(candidate));
    }

    /** 删除网络分类的覆盖值并返回新快照。 */
    @Transactional
    public synchronized CloudResourceConfigSnapshot resetNetwork() {
        return reset(CloudResourceConfigKey.Category.NETWORK);
    }

    /** 删除 OSS 分类的覆盖值并返回新快照。 */
    @Transactional
    public synchronized CloudResourceConfigSnapshot resetOss() {
        return reset(CloudResourceConfigKey.Category.OSS);
    }

    /** 删除高级分类的覆盖值并返回新快照。 */
    @Transactional
    public synchronized CloudResourceConfigSnapshot resetAdvanced() {
        return reset(CloudResourceConfigKey.Category.ADVANCED);
    }

    /** 删除 AutoDL 地址覆盖值并从环境变量或空默认值重新解析。 */
    @Transactional
    public synchronized CloudResourceConfigSnapshot resetAutodl() {
        repository.deleteByConfigKeyIn(List.of(AUTODL_BASE_URL_KEY));
        return publishAfterCommit(toSnapshot(parseAll()));
    }

    synchronized void restoreOverrides(Map<String, String> values) {
        for (var entry : values.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (!AUTODL_BASE_URL_KEY.equals(key) && CloudResourceConfigDefinition.all().stream()
                    .noneMatch(def -> def.key().equals(key))) throw new BusinessException("未知云配置项");
            if (AUTODL_BASE_URL_KEY.equals(key)) value = normalizeAutodlBaseUrl(value);
            repository.save(new CloudResourceConfigEntity(key, value, Instant.now()));
        }
        publishAfterCommit(toSnapshot(parseAll()));
    }

    private CloudResourceConfigSnapshot save(CloudResourceConfigKey.Category category, Map<String, String> updates) {
        List<CloudResourceConfigDefinition> definitions = CloudResourceConfigDefinition.inCategory(category);
        for (String key : updates.keySet()) {
            if (definitions.stream().noneMatch(definition -> definition.key().equals(key))) {
                throw new BusinessException("当前分类不支持配置字段: " + key);
            }
        }
        ParsedConfig candidate = parseAll();
        for (CloudResourceConfigDefinition definition : CloudResourceConfigDefinition.inCategory(category)) {
            if (updates.containsKey(definition.key())) {
                // 先把整个分类校验完，再写库，保存失败不留半套覆盖值。
                candidate.values().put(definition.id(), new Resolved(
                        CloudResourceConfigRules.parseAndValidate(definition, updates.get(definition.key())),
                        SOURCE_DATABASE));
            }
        }

        Instant now = Instant.now();
        for (CloudResourceConfigDefinition definition : CloudResourceConfigDefinition.inCategory(category)) {
            if (!updates.containsKey(definition.key())) {
                continue;
            }
            String value = candidate.values().get(definition.id()).parsed().text();
            CloudResourceConfigEntity entity = repository.findById(definition.key())
                    .orElseGet(() -> new CloudResourceConfigEntity(definition.key(), value, now));
            entity.setConfigValue(value);
            entity.setUpdatedAt(now);
            repository.save(entity);
        }

        return publishAfterCommit(toSnapshot(candidate));
    }

    private CloudResourceConfigSnapshot reset(CloudResourceConfigKey.Category category) {
        List<String> keys = CloudResourceConfigDefinition.inCategory(category).stream()
                .map(CloudResourceConfigDefinition::key)
                .toList();
        repository.deleteByConfigKeyIn(keys);
        return publishAfterCommit(toSnapshot(parseAll()));
    }

    /** 快照只在事务提交后替换；提交失败时内存快照保持与数据库一致。 */
    private CloudResourceConfigSnapshot publishAfterCommit(CloudResourceConfigSnapshot next) {
        PreparedProjection prepared = runtimeProjection == null ? null : runtimeProjection.apply(next);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish(next, prepared);
                }

                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED && prepared != null) {
                        prepared.close();
                    }
                }
            });
        } else {
            publish(next, prepared);
        }
        return next;
    }

    /** 与 snapshot() 共用同一把锁发布，保证其他线程可见且不产生数据竞争。 */
    private synchronized void publish(CloudResourceConfigSnapshot next, PreparedProjection prepared) {
        if (prepared != null) {
            prepared.apply();
        }
        current = next;
    }

    /** 数据库覆盖值 > 环境变量值 > 集中定义默认值。 */
    private ParsedConfig parseAll() {
        Map<String, CloudResourceConfigEntity> persisted = new LinkedHashMap<>();
        repository.findAll().forEach(entity -> persisted.put(entity.getConfigKey(), entity));

        Map<CloudResourceConfigKey, Resolved> resolved = new EnumMap<>(CloudResourceConfigKey.class);
        for (CloudResourceConfigDefinition definition : CloudResourceConfigDefinition.all()) {
            CloudResourceConfigEntity entity = persisted.get(definition.key());
            String value;
            String source;
            if (entity != null) {
                value = entity.getConfigValue();
                source = SOURCE_DATABASE;
            } else {
                String environmentValue = environment.getProperty(definition.environmentName());
                if (environmentValue != null) {
                    value = environmentValue;
                    source = SOURCE_ENVIRONMENT;
                } else {
                    value = definition.defaultValue();
                    source = SOURCE_DEFAULT;
                }
            }
            resolved.put(definition.id(), new Resolved(CloudResourceConfigRules.parseAndValidate(definition, value), source));
        }
        return new ParsedConfig(resolved, resolveAutodl(persisted));
    }

    private CloudResourceConfigSnapshot toSnapshot(ParsedConfig parsed) {
        Map<CloudResourceConfigKey, Resolved> resolved = parsed.values();
        Map<String, CloudResourceConfigSnapshot.ResolvedValue> values = new LinkedHashMap<>();
        for (CloudResourceConfigDefinition definition : CloudResourceConfigDefinition.all()) {
            Resolved item = resolved.get(definition.id());
            values.put(definition.key(), new CloudResourceConfigSnapshot.ResolvedValue(item.parsed().text(), item.source()));
        }

        return new CloudResourceConfigSnapshot(
                new CloudResourceConfigSnapshot.Network(
                        text(resolved, CloudResourceConfigKey.REGION_ID),
                        text(resolved, CloudResourceConfigKey.VPC_ID),
                        text(resolved, CloudResourceConfigKey.VSWITCH_ID),
                        text(resolved, CloudResourceConfigKey.SECURITY_GROUP_ID)),
                new CloudResourceConfigSnapshot.Oss(
                        resolved.get(CloudResourceConfigKey.OSS_ENABLED).parsed().booleanValue(),
                        effectivePublicEndpoint(resolved),
                        text(resolved, CloudResourceConfigKey.OSS_ENDPOINT),
                        text(resolved, CloudResourceConfigKey.OSS_AUTODL_ENDPOINT),
                        text(resolved, CloudResourceConfigKey.OSS_REGION),
                        text(resolved, CloudResourceConfigKey.OSS_BUCKET),
                        resolved.get(CloudResourceConfigKey.OSS_PATH_STYLE_ACCESS).parsed().booleanValue(),
                        resolved.get(CloudResourceConfigKey.OSS_PRESIGN_EXPIRATION_MINUTES).parsed().intValue()),
                new CloudResourceConfigSnapshot.Advanced(
                        text(resolved, CloudResourceConfigKey.DEFAULT_IMAGE),
                        text(resolved, CloudResourceConfigKey.DEFAULT_SHM_SIZE),
                        resolved.get(CloudResourceConfigKey.CREATE_TIMEOUT_SEC).parsed().intValue(),
                        resolved.get(CloudResourceConfigKey.FAILURE_LOG_TAIL_LINES).parsed().intValue(),
                        resolved.get(CloudResourceConfigKey.FAILURE_LOG_GRACE_SEC).parsed().intValue()),
                new CloudResourceConfigSnapshot.Autodl(parsed.autodl().baseUrl(), parsed.autodl().source()),
                Map.copyOf(values));
    }

    /** public 未显式配置时，兼容沿用显式配置的旧 ECI endpoint；两者都未覆盖时使用 public 默认值。 */
    private static String effectivePublicEndpoint(Map<CloudResourceConfigKey, Resolved> resolved) {
        Resolved publicEndpoint = resolved.get(CloudResourceConfigKey.OSS_PUBLIC_ENDPOINT);
        if (!SOURCE_DEFAULT.equals(publicEndpoint.source())) {
            return publicEndpoint.parsed().text();
        }
        Resolved eciEndpoint = resolved.get(CloudResourceConfigKey.OSS_ENDPOINT);
        if (!SOURCE_DEFAULT.equals(eciEndpoint.source())) {
            return eciEndpoint.parsed().text();
        }
        return publicEndpoint.parsed().text();
    }

    /** AutoDL 地址使用独立存储键，保持原三类定义和接口字段数量不变。 */
    private AutodlResolved resolveAutodl(Map<String, CloudResourceConfigEntity> persisted) {
        CloudResourceConfigEntity entity = persisted.get(AUTODL_BASE_URL_KEY);
        if (entity != null) {
            return new AutodlResolved(normalizeAutodlBaseUrl(entity.getConfigValue()), SOURCE_DATABASE);
        }
        String environmentValue = environment.getProperty(AUTODL_BASE_URL_PROPERTY);
        if (environmentValue == null) {
            environmentValue = environment.getProperty(AUTODL_BASE_URL_KEY);
        }
        if (environmentValue != null) {
            return new AutodlResolved(normalizeAutodlBaseUrl(environmentValue), SOURCE_ENVIRONMENT);
        }
        return new AutodlResolved("", SOURCE_DEFAULT);
    }

    /** 空地址表示保持未配置；非空值必须是带 HTTP(S) 协议和主机名的 URL。 */
    private static String normalizeAutodlBaseUrl(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return value;
        }
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("AutoDL API 地址：请输入有效的 URL");
        }
        String scheme = uri.getScheme();
        if (scheme == null || scheme.isBlank()
                || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                || uri.getHost() == null || uri.getHost().isBlank()) {
            throw new BusinessException("AutoDL API 地址：请输入有效的 URL");
        }
        return value;
    }

    private static String text(Map<CloudResourceConfigKey, Resolved> resolved, CloudResourceConfigKey key) {
        return resolved.get(key).parsed().text();
    }

    /** 单字段的解析结果和来源。 */
    private record Resolved(CloudResourceConfigRules.ParsedValue parsed, String source) {
    }

    private record AutodlResolved(String baseUrl, String source) {
    }

    private record ParsedConfig(Map<CloudResourceConfigKey, Resolved> values, AutodlResolved autodl) {
    }
}
