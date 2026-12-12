package com.xjicloud.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlTaskDefaultField;
import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlTaskDefaultProperty;
import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlTaskDefaultsResponse;
import com.xjicloud.config.SystemConfigRepository;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.CommandLinePropertySource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.stereotype.Service;

/** 将 AutoDL 训练默认值投影为带来源、状态和原因的只读视图。 */
@Service
public class AutoDlTaskDefaultsService {

    private static final String PREFIX = "training.clouds.autodl.";
    private static final String VALID = "valid";
    private static final String MISSING = "missing";
    private static final String INVALID = "invalid";
    private static final String DATABASE = "database";
    private static final String ENVIRONMENT = "environment";
    private static final String CONFIGURATION_FILE = "configuration-file";

    private final ConfigurableEnvironment environment;
    private final SystemConfigRepository systemConfigRepository;

    /** 注入 Spring 属性源和 system_config 覆盖仓库。 */
    public AutoDlTaskDefaultsService(
            ConfigurableEnvironment environment,
            SystemConfigRepository systemConfigRepository
    ) {
        this.environment = environment;
        this.systemConfigRepository = systemConfigRepository;
    }

    /** 返回主页使用的 8 个只读 Task Defaults 字段。 */
    public AutoDlTaskDefaultsResponse getTaskDefaults() {
        Map<PropertyKey, AutoDlTaskDefaultProperty> properties = resolveProperties();
        List<AutoDlTaskDefaultField> fields = List.of(
                scalarField("imageUuid", "镜像 UUID", properties.get(PropertyKey.IMAGE_UUID)),
                scalarField("gpuNameSet", "GPU 型号", properties.get(PropertyKey.GPU_NAME_SET)),
                scalarField("gpuCount", "GPU 数量", properties.get(PropertyKey.GPU_COUNT)),
                scalarField("cudaVersion", "CUDA 版本", properties.get(PropertyKey.CUDA_VERSION)),
                rangeField("cpuNumRange", "CPU 范围", properties.get(PropertyKey.CPU_NUM_FROM),
                        properties.get(PropertyKey.CPU_NUM_TO), "from", "to", false),
                rangeField("memorySizeRange", "内存范围（GiB）", properties.get(PropertyKey.MEMORY_SIZE_FROM_GIB),
                        properties.get(PropertyKey.MEMORY_SIZE_TO_GIB), "from", "to", false),
                rangeField("priceRange", "调度价格范围", properties.get(PropertyKey.PRICE_FROM_MILLI),
                        properties.get(PropertyKey.PRICE_TO_MILLI), "fromMilli", "toMilli", true),
                scalarField("maxRuntimeSeconds", "最大运行时间（秒）",
                        properties.get(PropertyKey.MAX_RUNTIME_SECONDS))
        );
        return new AutoDlTaskDefaultsResponse(fields);
    }

    /** 返回高级诊断使用的 13 个 Task Defaults 属性键。 */
    public List<AutoDlTaskDefaultProperty> getProperties() {
        return List.copyOf(resolveProperties().values());
    }

    /** 按固定键顺序读取数据库、环境变量或配置文件，并生成统一投影。 */
    private Map<PropertyKey, AutoDlTaskDefaultProperty> resolveProperties() {
        var runtime = systemConfigRepository.findById(TrainingSettingsService.KEY);
        if (runtime.isPresent()) {
            try {
                var settings = new ObjectMapper().readValue(runtime.get().getConfigValue(), TrainingSettingsService.Settings.class);
                var d = settings.autodl();
                Map<PropertyKey, AutoDlTaskDefaultProperty> effective = new EnumMap<>(PropertyKey.class);
                for (PropertyKey key : PropertyKey.values()) {
                    Object value = switch (key) {
                        case IMAGE_UUID -> d.imageUuid();
                        case GPU_NAME_SET -> d.gpuNameSet() == null ? null : String.join(",", d.gpuNameSet());
                        case GPU_COUNT -> d.gpuCount();
                        case CUDA_VERSION -> d.cudaVersion();
                        case CPU_NUM_FROM -> d.cpuNumFrom();
                        case CPU_NUM_TO -> d.cpuNumTo();
                        case MEMORY_SIZE_FROM_GIB -> d.memorySizeFromGib();
                        case MEMORY_SIZE_TO_GIB -> d.memorySizeToGib();
                        case PRICE_FROM_MILLI -> d.priceFromMilli();
                        case PRICE_TO_MILLI -> d.priceToMilli();
                        case DEPLOYMENT_TYPE -> d.deploymentType();
                        case REUSE_CONTAINER -> d.reuseContainer();
                        case MAX_RUNTIME_SECONDS -> d.maxRuntimeSeconds();
                    };
                    effective.put(key, parse(key, value == null ? null : value.toString(), DATABASE));
                }
                return effective;
            } catch (java.io.IOException | NullPointerException ex) {
                throw new IllegalStateException("训练配置无法读取", ex);
            }
        }
        Map<PropertyKey, AutoDlTaskDefaultProperty> properties = new EnumMap<>(PropertyKey.class);
        for (PropertyKey key : PropertyKey.values()) {
            properties.put(key, resolve(key));
        }
        return properties;
    }

    /** 运行时配置未保存时，从实际生效的环境变量或配置文件读取。 */
    private AutoDlTaskDefaultProperty resolve(PropertyKey key) {
        for (PropertySource<?> source : environment.getPropertySources()) {
            String name = source.getName().toLowerCase(Locale.ROOT);
            String origin = source instanceof SystemEnvironmentPropertySource
                    || source instanceof CommandLinePropertySource<?> || "systemproperties".equals(name)
                    ? ENVIRONMENT
                    : source.getClass().getName().contains("OriginTracked") || name.startsWith("config resource")
                            ? CONFIGURATION_FILE : null;
            if (origin == null) {
                continue;
            }
            Binder binder = new Binder(ConfigurationPropertySources.from(source));
            String value = key.kind == ValueKind.STRING_LIST
                    ? binder.bind(key.fullKey(), Bindable.listOf(String.class))
                            .map(items -> String.join(",", items)).orElse(null)
                    : binder.bind(key.fullKey(), String.class).orElse(null);
            if (value != null) {
                return parse(key, value, origin);
            }
        }
        return parse(key, null, MISSING);
    }

    /** 按属性类型解析字符串，并保留缺失值与显式空值的区别。 */
    private static AutoDlTaskDefaultProperty parse(PropertyKey key, String rawValue, String origin) {
        String raw = rawValue == null ? "" : rawValue.trim();
        Object value = raw;
        String status = raw.isEmpty() ? MISSING : VALID;
        String reason = raw.isEmpty() ? key.kind.missingReason : "配置有效";
        if (!raw.isEmpty()) switch (key.kind) {
            case TEXT -> { }
            case STRING_LIST -> {
                String normalized = raw.startsWith("[") && raw.endsWith("]")
                        ? raw.substring(1, raw.length() - 1) : raw;
                List<String> values = Arrays.stream(normalized.split(","))
                        .map(item -> item.trim().replaceAll("^['\"]|['\"]$", ""))
                        .filter(item -> !item.isBlank())
                        .toList();
                value = values.isEmpty() ? "" : values;
                if (values.isEmpty()) {
                    status = MISSING;
                    reason = key.kind.missingReason;
                }
            }
            case POSITIVE_INTEGER -> {
                try {
                    int number = Integer.parseInt(raw);
                    value = number;
                    if (number == 0) {
                        status = MISSING;
                        reason = "值为 0，按未配置处理";
                    } else if (key == PropertyKey.CUDA_VERSION && (number < 111 || number > 1000)) {
                        status = INVALID;
                        reason = "CUDA 版本编码须在 111 至 1000 之间（11.1 至 100.0）";
                    } else if (number < 0) {
                        status = INVALID;
                        reason = "必须为正整数";
                    }
                } catch (NumberFormatException ex) {
                    status = INVALID;
                    reason = "不是有效整数";
                }
            }
            case BOOLEAN -> {
                if ("true".equalsIgnoreCase(raw) || "false".equalsIgnoreCase(raw)) {
                    value = Boolean.parseBoolean(raw);
                } else {
                    status = INVALID;
                    reason = "只能填写 true 或 false";
                }
            }
        }
        String source = rawValue == null || (MISSING.equals(status) && !rawValue.isBlank()) ? MISSING : origin;
        return new AutoDlTaskDefaultProperty(key.fullKey(), rawValue == null ? null : value, status, source, reason);
    }

    /** 将单值属性转换为展示字段。 */
    private static AutoDlTaskDefaultField scalarField(String key, String label, AutoDlTaskDefaultProperty property) {
        return new AutoDlTaskDefaultField(
                key,
                label,
                property.value(),
                null,
                property.status(),
                property.source(),
                property.reason()
        );
    }

    /** 将起止属性合并为范围字段，并生成状态、来源和价格展示值。 */
    private static AutoDlTaskDefaultField rangeField(
            String key,
            String label,
            AutoDlTaskDefaultProperty from,
            AutoDlTaskDefaultProperty to,
            String fromKey,
            String toKey,
            boolean price
    ) {
        Integer fromNumber = integerValue(from.value());
        Integer toNumber = integerValue(to.value());
        boolean bothMissing = MISSING.equals(from.status()) && MISSING.equals(to.status());
        boolean valid = VALID.equals(from.status()) && VALID.equals(to.status())
                && fromNumber != null && toNumber != null && fromNumber <= toNumber;
        String status = bothMissing ? MISSING : valid ? VALID : INVALID;
        String reason = valid ? "配置有效" : bothMissing ? "未配置该范围"
                : !VALID.equals(from.status()) ? "起始值无效：" + from.reason()
                : !VALID.equals(to.status()) ? "结束值无效：" + to.reason()
                : "起始值不能大于结束值";
        String source = DATABASE.equals(from.source()) || DATABASE.equals(to.source()) ? DATABASE
                : ENVIRONMENT.equals(from.source()) || ENVIRONMENT.equals(to.source()) ? ENVIRONMENT
                : CONFIGURATION_FILE.equals(from.source()) || CONFIGURATION_FILE.equals(to.source())
                        ? CONFIGURATION_FILE : MISSING;
        Object displayValue = price && fromNumber != null && toNumber != null
                ? orderedMap("fromYuanPerHour", fromNumber / 1000.0, "toYuanPerHour", toNumber / 1000.0,
                        "unit", "元/小时")
                : null;
        return new AutoDlTaskDefaultField(
                key,
                label,
                orderedMap(fromKey, from.value(), toKey, to.value()),
                displayValue,
                status,
                source,
                reason
        );
    }

    /** 读取整数对象，非整数返回 null。 */
    private static Integer integerValue(Object value) {
        return value instanceof Integer number ? number : null;
    }

    /** 创建允许 null 值且保持顺序的 Map。 */
    private static Map<String, Object> orderedMap(Object... entries) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (int index = 0; index < entries.length; index += 2) {
            values.put((String) entries[index], entries[index + 1]);
        }
        return values;
    }

    /** 支持的属性值类型。 */
    private enum ValueKind {
        TEXT("未配置文本值"),
        STRING_LIST("未配置 GPU 型号"),
        POSITIVE_INTEGER("未配置整数值"),
        BOOLEAN("未配置布尔值");

        private final String missingReason;

        /** 保存该类型缺失时展示的原因。 */
        ValueKind(String missingReason) {
            this.missingReason = missingReason;
        }
    }

    /** Task Defaults 的固定属性键、类型和诊断顺序。 */
    private enum PropertyKey {
        IMAGE_UUID("image-uuid", ValueKind.TEXT),
        GPU_NAME_SET("gpu-name-set", ValueKind.STRING_LIST),
        GPU_COUNT("gpu-count", ValueKind.POSITIVE_INTEGER),
        CUDA_VERSION("cuda-version", ValueKind.POSITIVE_INTEGER),
        CPU_NUM_FROM("cpu-num-from", ValueKind.POSITIVE_INTEGER),
        CPU_NUM_TO("cpu-num-to", ValueKind.POSITIVE_INTEGER),
        MEMORY_SIZE_FROM_GIB("memory-size-from-gib", ValueKind.POSITIVE_INTEGER),
        MEMORY_SIZE_TO_GIB("memory-size-to-gib", ValueKind.POSITIVE_INTEGER),
        PRICE_FROM_MILLI("price-from-milli", ValueKind.POSITIVE_INTEGER),
        PRICE_TO_MILLI("price-to-milli", ValueKind.POSITIVE_INTEGER),
        DEPLOYMENT_TYPE("deployment-type", ValueKind.TEXT),
        REUSE_CONTAINER("reuse-container", ValueKind.BOOLEAN),
        MAX_RUNTIME_SECONDS("max-runtime-seconds", ValueKind.POSITIVE_INTEGER);

        private final String suffix;
        private final ValueKind kind;

        /** 保存属性后缀与解析类型。 */
        PropertyKey(String suffix, ValueKind kind) {
            this.suffix = suffix;
            this.kind = kind;
        }

        /** 返回完整配置键。 */
        private String fullKey() {
            return PREFIX + suffix;
        }
    }

}
