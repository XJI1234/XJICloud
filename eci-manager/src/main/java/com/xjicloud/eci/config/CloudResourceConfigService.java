package com.xjicloud.eci.config;

import com.xjicloud.eci.common.BusinessException;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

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

    /** 当前三个分类的不可变快照。 */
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

    private CloudResourceConfigSnapshot save(CloudResourceConfigKey.Category category, Map<String, String> updates) {
        List<CloudResourceConfigDefinition> definitions = CloudResourceConfigDefinition.inCategory(category);
        for (String key : updates.keySet()) {
            if (definitions.stream().noneMatch(definition -> definition.key().equals(key))) {
                throw new BusinessException("当前分类不支持配置字段: " + key);
            }
        }
        Map<CloudResourceConfigKey, Resolved> candidate = parseAll();
        for (CloudResourceConfigDefinition definition : CloudResourceConfigDefinition.inCategory(category)) {
            if (updates.containsKey(definition.key())) {
                // 先把整个分类校验完，再写库，保存失败不留半套覆盖值。
                candidate.put(definition.id(), new Resolved(
                        CloudResourceConfigRules.parseAndValidate(definition, updates.get(definition.key())),
                        SOURCE_DATABASE));
            }
        }

        Instant now = Instant.now();
        for (CloudResourceConfigDefinition definition : CloudResourceConfigDefinition.inCategory(category)) {
            if (!updates.containsKey(definition.key())) {
                continue;
            }
            String value = candidate.get(definition.id()).parsed().text();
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
    private Map<CloudResourceConfigKey, Resolved> parseAll() {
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
        return resolved;
    }

    private CloudResourceConfigSnapshot toSnapshot(Map<CloudResourceConfigKey, Resolved> resolved) {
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

    private static String text(Map<CloudResourceConfigKey, Resolved> resolved, CloudResourceConfigKey key) {
        return resolved.get(key).parsed().text();
    }

    /** 单字段的解析结果和来源。 */
    private record Resolved(CloudResourceConfigRules.ParsedValue parsed, String source) {
    }
}
