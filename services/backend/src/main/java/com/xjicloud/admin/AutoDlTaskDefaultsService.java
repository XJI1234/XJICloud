package com.xjicloud.admin;

import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlTaskDefaultField;
import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlTaskDefaultProperty;
import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlTaskDefaultsResponse;
import com.xjicloud.config.SystemConfig;
import com.xjicloud.config.SystemConfigRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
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

    private static final List<KeyDefinition> KEYS = List.of(
            new KeyDefinition("image-uuid", ValueKind.TEXT),
            new KeyDefinition("gpu-name-set", ValueKind.STRING_LIST),
            new KeyDefinition("gpu-count", ValueKind.POSITIVE_INTEGER),
            new KeyDefinition("cuda-version", ValueKind.POSITIVE_INTEGER),
            new KeyDefinition("cpu-num-from", ValueKind.POSITIVE_INTEGER),
            new KeyDefinition("cpu-num-to", ValueKind.POSITIVE_INTEGER),
            new KeyDefinition("memory-size-from-gib", ValueKind.POSITIVE_INTEGER),
            new KeyDefinition("memory-size-to-gib", ValueKind.POSITIVE_INTEGER),
            new KeyDefinition("price-from-milli", ValueKind.POSITIVE_INTEGER),
            new KeyDefinition("price-to-milli", ValueKind.POSITIVE_INTEGER),
            new KeyDefinition("deployment-type", ValueKind.TEXT),
            new KeyDefinition("reuse-container", ValueKind.BOOLEAN),
            new KeyDefinition("max-runtime-seconds", ValueKind.POSITIVE_INTEGER)
    );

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
        List<PropertyView> properties = loadPropertyViews();
        List<AutoDlTaskDefaultField> fields = List.of(
                scalarField("imageUuid", "镜像 UUID", find(properties, "image-uuid")),
                scalarField("gpuNameSet", "GPU 型号", find(properties, "gpu-name-set")),
                scalarField("gpuCount", "GPU 数量", find(properties, "gpu-count")),
                scalarField("cudaVersion", "CUDA 版本", find(properties, "cuda-version")),
                rangeField("cpuNumRange", "CPU 范围", find(properties, "cpu-num-from"),
                        find(properties, "cpu-num-to"), "from", "to", false),
                rangeField("memorySizeRange", "内存范围（GiB）", find(properties, "memory-size-from-gib"),
                        find(properties, "memory-size-to-gib"), "from", "to", false),
                rangeField("priceRange", "调度价格范围", find(properties, "price-from-milli"),
                        find(properties, "price-to-milli"), "fromMilli", "toMilli", true),
                scalarField("maxRuntimeSeconds", "最大运行时间（秒）", find(properties, "max-runtime-seconds"))
        );
        return new AutoDlTaskDefaultsResponse(fields);
    }

    /** 返回高级诊断使用的 13 个 Task Defaults 属性键。 */
    public List<AutoDlTaskDefaultProperty> getProperties() {
        return loadPropertyViews().stream()
                .map(property -> new AutoDlTaskDefaultProperty(
                        property.definition().key(),
                        property.value(),
                        property.status(),
                        property.source(),
                        property.reason()))
                .toList();
    }

    /** 读取数据库覆盖值，并逐个解析环境变量或配置文件属性。 */
    private List<PropertyView> loadPropertyViews() {
        List<String> keys = KEYS.stream().map(KeyDefinition::key).toList();
        Map<String, SystemConfig> databaseValues = new LinkedHashMap<>();
        systemConfigRepository.findAllById(keys)
                .forEach(config -> databaseValues.put(config.getConfigKey(), config));
        return KEYS.stream()
                .map(definition -> propertyView(definition, resolve(definition, databaseValues.get(definition.key()))))
                .toList();
    }

    /** 数据库是最高优先级来源，其余按 Spring 属性源顺序查找。 */
    private ResolvedKey resolve(KeyDefinition definition, SystemConfig databaseOverride) {
        if (databaseOverride != null) {
            return new ResolvedKey(definition, databaseOverride.getConfigValue(), DATABASE);
        }
        for (PropertySource<?> source : environment.getPropertySources()) {
            if ("configurationProperties".equals(source.getName())) {
                continue;
            }
            Optional<String> sourceLabel = sourceLabel(source);
            if (sourceLabel.isEmpty()) {
                continue;
            }
            Optional<String> value = readProperty(source, definition.key());
            if (value.isPresent()) {
                return new ResolvedKey(definition, value.get(), sourceLabel.get());
            }
        }
        return new ResolvedKey(definition, null, MISSING);
    }

    /** 从单个属性源读取标量、环境变量或 YAML 列表。 */
    private Optional<String> readProperty(PropertySource<?> source, String key) {
        Object direct = source.getProperty(key);
        if (direct != null) {
            return Optional.of(textValue(direct));
        }
        List<String> indexed = new ArrayList<>();
        for (int index = 0; index < 256; index++) {
            Object value = source.getProperty(key + "[" + index + "]");
            if (value == null) {
                break;
            }
            indexed.add(textValue(value));
        }
        return indexed.isEmpty() ? Optional.empty() : Optional.of(String.join(",", indexed));
    }

    /** 只将明确的属性源归类为契约允许的来源名称。 */
    private static Optional<String> sourceLabel(PropertySource<?> source) {
        String name = source.getName().toLowerCase(Locale.ROOT);
        String className = source.getClass().getName();
        if ("systemenvironment".equals(name)
                || "systemproperties".equals(name)
                || "commandlineargs".equals(name)
                || name.contains("test properties")) {
            return Optional.of(ENVIRONMENT);
        }
        if (className.contains("OriginTracked") || name.startsWith("config resource")) {
            return Optional.of(CONFIGURATION_FILE);
        }
        return Optional.empty();
    }

    /** 解析并校验单个属性，保留原始值用于缺失或非法展示。 */
    private static PropertyView propertyView(KeyDefinition definition, ResolvedKey resolved) {
        ParsedValue parsed = parse(definition, resolved.rawValue());
        boolean explicitlyEmpty = resolved.rawValue() != null && resolved.rawValue().isBlank();
        String source = explicitlyEmpty || !MISSING.equals(parsed.status())
                ? resolved.origin()
                : MISSING;
        return new PropertyView(definition, parsed.value(), parsed.status(), source, parsed.reason());
    }

    /** 按属性类型解析字符串并生成状态原因。 */
    private static ParsedValue parse(KeyDefinition definition, String rawValue) {
        String raw = rawValue == null ? "" : rawValue.trim();
        ParsedValue parsed = switch (definition.kind()) {
            case TEXT -> raw.isEmpty()
                    ? missing("未配置文本值")
                    : new ParsedValue(raw, VALID, "配置有效");
            case STRING_LIST -> parseStringList(raw);
            case POSITIVE_INTEGER -> parsePositiveInteger(raw);
            case BOOLEAN -> parseBoolean(raw);
        };
        return rawValue == null ? new ParsedValue(null, parsed.status(), parsed.reason()) : parsed;
    }

    /** 解析 GPU 型号列表，空列表按缺失处理。 */
    private static ParsedValue parseStringList(String rawValue) {
        if (rawValue.isEmpty()) {
            return missing("未配置 GPU 型号");
        }
        String normalized = rawValue.trim();
        if (normalized.startsWith("[") && normalized.endsWith("]")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        List<String> values = new ArrayList<>();
        for (String item : normalized.split(",")) {
            String value = item.trim().replaceAll("^['\"]|['\"]$", "");
            if (!value.isBlank()) {
                values.add(value);
            }
        }
        if (values.isEmpty()) {
            return missing("未配置 GPU 型号");
        }
        return new ParsedValue(values, VALID, "配置有效");
    }

    /** 解析正整数；0 视为缺失，负数或非数字视为非法。 */
    private static ParsedValue parsePositiveInteger(String rawValue) {
        if (rawValue.isEmpty()) {
            return missing("未配置整数值");
        }
        try {
            int value = Integer.parseInt(rawValue);
            if (value == 0) {
                return new ParsedValue(0, MISSING, "值为 0，按未配置处理");
            }
            if (value < 0) {
                return new ParsedValue(value, INVALID, "必须为正整数");
            }
            return new ParsedValue(value, VALID, "配置有效");
        } catch (NumberFormatException ex) {
            return new ParsedValue(rawValue, INVALID, "不是有效整数");
        }
    }

    /** 解析布尔值，非法文本保持可见。 */
    private static ParsedValue parseBoolean(String rawValue) {
        if (rawValue.isEmpty()) {
            return missing("未配置布尔值");
        }
        if ("true".equalsIgnoreCase(rawValue) || "false".equalsIgnoreCase(rawValue)) {
            return new ParsedValue(Boolean.parseBoolean(rawValue), VALID, "配置有效");
        }
        return new ParsedValue(rawValue, INVALID, "只能填写 true 或 false");
    }

    /** 将单值属性转换为展示字段。 */
    private static AutoDlTaskDefaultField scalarField(String key, String label, PropertyView property) {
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

    /** 将起止属性合并为范围字段，并校验起止顺序。 */
    private static AutoDlTaskDefaultField rangeField(
            String key,
            String label,
            PropertyView from,
            PropertyView to,
            String fromKey,
            String toKey,
            boolean price
    ) {
        String status = rangeStatus(from, to);
        String reason = rangeReason(from, to, status);
        String source = rangeSource(from, to);
        Map<String, Object> value = orderedMap(
                fromKey, from.value(),
                toKey, to.value()
        );
        Object displayValue = price ? priceDisplay(from.value(), to.value()) : null;
        return new AutoDlTaskDefaultField(key, label, value, displayValue, status, source, reason);
    }

    /** 根据起止状态判断范围是否完整且有序。 */
    private static String rangeStatus(PropertyView from, PropertyView to) {
        if (MISSING.equals(from.status()) && MISSING.equals(to.status())) {
            return MISSING;
        }
        if (!VALID.equals(from.status()) || !VALID.equals(to.status())) {
            return INVALID;
        }
        Integer fromValue = integerValue(from.value());
        Integer toValue = integerValue(to.value());
        return fromValue != null && toValue != null && fromValue <= toValue ? VALID : INVALID;
    }

    /** 生成范围状态对应的可理解原因。 */
    private static String rangeReason(PropertyView from, PropertyView to, String status) {
        if (VALID.equals(status)) {
            return "配置有效";
        }
        if (MISSING.equals(status)) {
            return "未配置该范围";
        }
        if (!VALID.equals(from.status())) {
            return "起始值无效：" + from.reason();
        }
        if (!VALID.equals(to.status())) {
            return "结束值无效：" + to.reason();
        }
        return "起始值不能大于结束值";
    }

    /** 范围字段优先显示最高优先级来源，全部缺失时显示 missing。 */
    private static String rangeSource(PropertyView from, PropertyView to) {
        if (DATABASE.equals(from.source()) || DATABASE.equals(to.source())) {
            return DATABASE;
        }
        if (ENVIRONMENT.equals(from.source()) || ENVIRONMENT.equals(to.source())) {
            return ENVIRONMENT;
        }
        if (CONFIGURATION_FILE.equals(from.source()) || CONFIGURATION_FILE.equals(to.source())) {
            return CONFIGURATION_FILE;
        }
        return MISSING;
    }

    /** 将官方“元 × 1000”整数转换为元/小时展示值。 */
    private static Object priceDisplay(Object from, Object to) {
        Integer fromMilli = integerValue(from);
        Integer toMilli = integerValue(to);
        if (fromMilli == null || toMilli == null) {
            return null;
        }
        return orderedMap(
                "fromYuanPerHour", fromMilli / 1000.0,
                "toYuanPerHour", toMilli / 1000.0,
                "unit", "元/小时"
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

    /** 按后缀查找已解析属性。 */
    private static PropertyView find(List<PropertyView> properties, String suffix) {
        return properties.stream()
                .filter(property -> property.definition().suffix().equals(suffix))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("缺少 AutoDL Task Defaults 属性: " + suffix));
    }

    /** 将属性源值转换成稳定字符串。 */
    private static String textValue(Object value) {
        if (value instanceof Collection<?> collection) {
            return collection.stream().map(String::valueOf).reduce((left, right) -> left + "," + right).orElse("");
        }
        return String.valueOf(value);
    }

    /** 创建保留空值展示的缺失状态结果。 */
    private static ParsedValue missing(String reason) {
        return new ParsedValue("", MISSING, reason);
    }

    /** 支持的属性值类型。 */
    private enum ValueKind {
        TEXT,
        STRING_LIST,
        POSITIVE_INTEGER,
        BOOLEAN
    }

    /** Task Defaults 的固定属性键和类型。 */
    private record KeyDefinition(String suffix, ValueKind kind) {
        /** 返回完整训练默认值属性键。 */
        private String key() {
            return PREFIX + suffix;
        }
    }

    /** 属性源解析出的原始值和来源。 */
    private record ResolvedKey(KeyDefinition definition, String rawValue, String origin) {
    }

    /** 单个属性解析后的展示值、状态和原因。 */
    private record ParsedValue(Object value, String status, String reason) {
    }

    /** 单个属性在展示和诊断中的统一投影。 */
    private record PropertyView(
            KeyDefinition definition,
            Object value,
            String status,
            String source,
            String reason
    ) {
    }
}
