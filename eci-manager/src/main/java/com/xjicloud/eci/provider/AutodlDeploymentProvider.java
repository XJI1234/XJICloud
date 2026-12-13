package com.xjicloud.eci.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * AutoDL 私有云弹性部署 provider：调用官方 API 创建、查询、停止与删除部署。
 * <p>
 * 不缓存 Token：每次调用都向 {@link #tokenSupplier} 取当前 Token，PUT 热切后立即生效。
 * 不把 Token 写入异常文案或日志。
 */
public class AutodlDeploymentProvider implements EciProvider {

    public static final String CREATE_PATH = "/api/v1/dev/deployment";
    public static final String LIST_PATH = "/api/v1/dev/deployment/list";
    public static final String STOP_PATH = "/api/v1/dev/deployment/operate";

    static final String LOG_UNSUPPORTED = "AutoDL 私有云弹性部署未提供容器日志下载接口";

    private static final int LIST_PAGE_SIZE = 100;
    private static final int LIST_MAX_PAGES = 10;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private final Supplier<String> baseUrlSupplier;
    private final Supplier<String> tokenSupplier;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public AutodlDeploymentProvider(String baseUrl, Supplier<String> tokenSupplier, ObjectMapper objectMapper) {
        this(() -> baseUrl, tokenSupplier, objectMapper);
    }

    public AutodlDeploymentProvider(
            Supplier<String> baseUrlSupplier, Supplier<String> tokenSupplier, ObjectMapper objectMapper) {
        this.baseUrlSupplier = baseUrlSupplier == null ? () -> "" : baseUrlSupplier;
        this.tokenSupplier = tokenSupplier == null ? () -> "" : tokenSupplier;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    }

    // Pin both values for one operation, including all pages, even during a hot credential change.
    public AutodlDeploymentProvider snapshot() {
        String url = baseUrlSupplier.get();
        String token = tokenSupplier.get();
        return new AutodlDeploymentProvider(url, token, objectMapper, httpClient);
    }

    private AutodlDeploymentProvider(String url, String token, ObjectMapper mapper, HttpClient client) {
        baseUrlSupplier = () -> url;
        tokenSupplier = () -> token;
        objectMapper = mapper;
        httpClient = client;
    }

    public String scopeFingerprint() {
        String url = baseUrlSupplier.get();
        String token = tokenSupplier.get();
        if (url == null || url.isBlank() || token == null || token.isBlank()) return null;
        try {
            byte[] bytes = (stripTrailingSlash(url.trim()) + "\n" + token).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    @Override
    public String create(CreateSpec spec, String clientToken) {
        return create(spec, clientToken, true);
    }

    /** 仅供生命周期处理器在持久化首次调用标记后使用。 */
    public String createFirstAttempt(CreateSpec spec, String clientToken) {
        return create(spec, clientToken, false);
    }

    private String create(CreateSpec spec, String clientToken, boolean reconcileFirst) {
        AutodlDeploymentSpec autodl = spec.autodl();
        if (autodl == null) {
            throw rejected("AutoDL 创建参数缺失（autodl 为空）");
        }
        String imageUuid = requireText(autodl.imageUuid(), "imageUuid");
        requireGpuNames(autodl);
        if (autodl.cudaVersion() == null || autodl.cudaVersion() < 111 || autodl.cudaVersion() > 1000) {
            throw rejected("AutoDL cudaVersion 须在 111 至 1000 之间（11.1 至 100.0）");
        }
        requirePositive(autodl.gpuCount(), "gpuCount");
        requireRange(autodl.cpuNumFrom(), autodl.cpuNumTo(), "cpuNum");
        requireRange(autodl.memorySizeFromGiB(), autodl.memorySizeToGiB(), "memorySize");
        requireRange(autodl.priceFromMilli(), autodl.priceToMilli(), "price");
        String cmd = buildCmd(spec);
        if (cmd.isBlank()) {
            throw rejected("AutoDL 启动命令为空");
        }

        String name = deploymentName(spec, clientToken);
        // 创建结果不确定（超时/断连/进程中断）时不得重复创建计费部署：
        // 以执行绑定的部署名做持久对账，查到本次执行已创建的部署就直接复用其 uuid。
        if (reconcileFirst) {
            String reconciled = findDeploymentUuidByName(name);
            if (reconciled != null) {
                return reconciled;
            }
        }

        ObjectNode body = objectMapper.createObjectNode();
        body.put("name", name);
        String deploymentType = autodl.deploymentType() == null || autodl.deploymentType().isBlank()
                ? "Container" : autodl.deploymentType().trim();
        body.put("deployment_type", deploymentType);
        body.put("reuse_container", autodl.reuseContainer() == null || autodl.reuseContainer());
        ObjectNode template = body.putObject("container_template");
        template.put("image_uuid", imageUuid);
        ArrayNode gpuSet = template.putArray("gpu_name_set");
        autodl.gpuNameSet().stream().map(String::trim).filter(gpuName -> !gpuName.isEmpty()).forEach(gpuSet::add);
        template.put("cuda_v", autodl.cudaVersion());
        template.put("gpu_num", autodl.gpuCount());
        template.put("cpu_num_from", autodl.cpuNumFrom());
        template.put("cpu_num_to", autodl.cpuNumTo());
        template.put("memory_size_from", autodl.memorySizeFromGiB());
        template.put("memory_size_to", autodl.memorySizeToGiB());
        template.put("price_from", autodl.priceFromMilli());
        template.put("price_to", autodl.priceToMilli());
        template.put("cmd", cmd);

        JsonNode response = send("POST", CREATE_PATH, body.toString(), "AutoDL 创建部署");
        JsonNode data = response.path("data");
        String deploymentUuid = data.path("deployment_uuid").asText("");
        if (deploymentUuid.isBlank()) {
            throw new CloudOperationException("AutoDL 创建部署未返回 deployment_uuid，创建结果未知", CloudOperationKind.UNKNOWN_OUTCOME);
        }
        return deploymentUuid;
    }

    /** 部署名以 clientToken（本地实例 id，重试不变）唯一化，供不确定结果对账复用。 */
    static String deploymentName(CreateSpec spec, String clientToken) {
        String base = spec.name() == null || spec.name().isBlank() ? "xjicloud-training" : spec.name().trim();
        String token = clientToken == null ? "" : clientToken.trim();
        return token.isEmpty() ? base : base + "-" + token;
    }

    /**
     * 按部署名对账：查到本次执行已创建的部署就返回其 uuid；查询本身失败按 retryable 抛出，
     * 绝不在“不确定是否已创建”时再创建。
     */
    private String findDeploymentUuidByName(String name) {
        JsonNode deployment = findDeployment(
                item -> {
                    if (item.path("name").asText("").isBlank()) throw uncertain("AutoDL 部署列表缺少名称");
                    return name.equals(item.path("name").asText(""));
                },
                "AutoDL 对账部署列表");
        return deployment == null ? null : deployment.path("uuid").asText("");
    }

    /** 查询已提交的创建请求；取消后不得再调用创建接口。 */
    public String reconcileCreate(CreateSpec spec, String clientToken) {
        return findDeploymentUuidByName(deploymentName(spec, clientToken));
    }

    /**
     * 可靠遍历部署列表：只有列表结构合法、分页信息有效且所有相关页都查完，才允许判定“部署不存在”。
     * <p>
     * 结构异常、页数超过上限、命中项缺 uuid 或查询失败都抛 retryable——调用方不得据此新建部署，
     * 也不得把仍在运行的部署当作已清理。
     */
    private JsonNode findDeployment(Predicate<JsonNode> matcher, String operation) {
        int maxPage = 0;
        for (int pageIndex = 1; pageIndex <= LIST_MAX_PAGES; pageIndex++) {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("page_index", pageIndex);
            body.put("page_size", LIST_PAGE_SIZE);
            JsonNode page = send("POST", LIST_PATH, body.toString(), operation);
            JsonNode data = page.path("data");
            JsonNode list = data.path("list");
            if (!list.isArray()) {
                throw uncertain(operation + " 返回的部署列表结构异常（data.list 不是数组），无法确认部署是否存在");
            }
            maxPage = data.path("max_page").asInt(0);
            if (maxPage < 1) {
                throw uncertain(operation + " 返回的部署分页信息无效（max_page=" + maxPage + "），无法确认部署是否存在");
            }
            for (JsonNode item : list) {
                if (matcher.test(item)) {
                    String uuid = item.path("uuid").asText("");
                    if (uuid.isBlank()) {
                        throw uncertain(operation + " 命中目标部署但缺少 uuid，无法确认部署标识");
                    }
                    return item;
                }
            }
            if (pageIndex >= maxPage) {
                return null;
            }
        }
        throw uncertain(operation + " 需要遍历 " + maxPage + " 页，超过上限 " + LIST_MAX_PAGES
                + "，无法确认部署是否存在");
    }

    private static CloudOperationException uncertain(String message) {
        return new CloudOperationException(message, CloudOperationKind.RETRYABLE);
    }

    @Override
    public CloudInstanceView describe(String cloudInstanceId) {
        JsonNode deployment = findDeployment(
                item -> cloudInstanceId.equals(item.path("uuid").asText("")),
                "AutoDL 查询部署列表");
        if (deployment == null) {
            return new CloudInstanceView(cloudInstanceId, "NotFound", "deployment not found");
        }
        return toView(cloudInstanceId, deployment);
    }

    @Override
    public String fetchContainerLog(String cloudInstanceId, int tailLines) {
        return LOG_UNSUPPORTED;
    }

    @Override
    public void delete(String cloudInstanceId) {
        ObjectNode stop = objectMapper.createObjectNode();
        stop.put("deployment_uuid", cloudInstanceId);
        stop.put("operate", "stop");
        try {
            send("PUT", STOP_PATH, stop.toString(), "AutoDL 停止部署");
        } catch (AutodlNotFoundException ex) {
            // 已不存在：继续确认删除结果
        }

        ObjectNode delete = objectMapper.createObjectNode();
        delete.put("deployment_uuid", cloudInstanceId);
        try {
            send("DELETE", CREATE_PATH, delete.toString(), "AutoDL 删除部署");
        } catch (AutodlNotFoundException ignored) {
            // 幂等：已不存在即视为服务端确认不存在
        }
    }

    /**
     * 官方部署状态映射：running→Running；stopped/finished→Stopped；失败类→Failed。
     * 其余状态原样记录，调用方按「未到终态」等待。
     */
    private CloudInstanceView toView(String cloudInstanceId, JsonNode deployment) {
        String status = deployment.path("status").asText("");
        int runningNum = deployment.path("running_num").asInt(0);
        int startingNum = deployment.path("starting_num").asInt(0);
        String detail = "AutoDL deployment status=" + status;
        if (runningNum > 0 || "running".equalsIgnoreCase(status)) {
            return new CloudInstanceView(cloudInstanceId, "Running", detail);
        }
        String normalized = status == null ? "" : status.toLowerCase(java.util.Locale.ROOT);
        if (normalized.contains("fail") || normalized.contains("error")) {
            return new CloudInstanceView(cloudInstanceId, "Failed", detail);
        }
        if ("stopped".equals(normalized) || "finished".equals(normalized)) {
            return new CloudInstanceView(cloudInstanceId, "Stopped", detail);
        }
        if (startingNum > 0 || "starting".equals(normalized) || "creating".equals(normalized)) {
            return new CloudInstanceView(cloudInstanceId, "Starting", detail);
        }
        return new CloudInstanceView(cloudInstanceId, status == null || status.isBlank() ? "Pending" : status, detail);
    }

    /** AutoDL 启动器将 cmd 放入 bash -c 的双引号中，需保护两层 shell。 */
    static String buildCmd(CreateSpec spec) {
        List<String> parts = new ArrayList<>();
        if (spec.command() != null) {
            parts.addAll(spec.command());
        }
        if (spec.args() != null) {
            parts.addAll(spec.args());
        }
        if (String.join(" ", parts).trim().isEmpty()) {
            return "";
        }
        Map<String, String> env = spec.env() == null ? Map.of() : spec.env();
        StringBuilder builder = new StringBuilder("env");
        new TreeMap<>(env).forEach((key, value) ->
                builder.append(' ').append(shellQuote(key + "=" + (value == null ? "" : value))));
        parts.forEach(part -> builder.append(' ').append(shellQuote(part)));
        // AutoDL 仅将启动命令的标准输出写入日志；合并标准错误以保留失败原因。
        builder.append(" 2>&1");
        return builder.toString().replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("$", "\\$").replace("`", "\\`");
    }

    private static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private JsonNode send(String method, String path, String payload, String operation) {
        String token = tokenSupplier.get();
        if (token == null || token.isBlank()) {
            throw rejected("AutoDL Token 未配置（PUT /runtime-credentials resource=AUTODL）");
        }
        String configuredBaseUrl = baseUrlSupplier.get();
        String baseUrl = configuredBaseUrl == null ? "" : configuredBaseUrl.trim();
        if (baseUrl.isEmpty()) {
            throw rejected("AutoDL 服务地址未配置（eci.autodl.base-url / ECI_AUTODL_BASE_URL）");
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(stripTrailingSlash(baseUrl) + path))
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", token)
                .header("Content-Type", "application/json");
        if ("DELETE".equals(method)) {
            builder.method("DELETE", HttpRequest.BodyPublishers.ofString(payload));
        } else if ("PUT".equals(method)) {
            builder.PUT(HttpRequest.BodyPublishers.ofString(payload));
        } else {
            builder.POST(HttpRequest.BodyPublishers.ofString(payload));
        }

        HttpResponse<String> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException ex) {
            throw new CloudOperationException("AutoDL 连接失败，请检查服务地址与网络", CloudOperationKind.RETRYABLE);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new CloudOperationException("AutoDL 调用被中断", CloudOperationKind.RETRYABLE);
        }

        int status = response.statusCode();
        if (status == 401 || status == 403) {
            throw new CloudOperationException(operation + " 鉴权失败（HTTP " + status + "）: Token 无效或权限不足; "
                    + "保留执行信息，替换 Token 后可重试", CloudOperationKind.REJECTED);
        }
        if (status == 404) {
            // 只有官方响应体明确表明“该部署不存在”才算资源级确认；
            // 裸 404（接口路径/网关/反向代理）不能当作已删除，保持可重试。
            if (isDocumentedAbsence(response.body())) {
                throw new AutodlNotFoundException();
            }
            throw new CloudOperationException(operation + " 返回 HTTP 404 但未确认资源不存在，按可重试处理",
                    CloudOperationKind.RETRYABLE);
        }
        if (status < 200 || status >= 300) {
            throw new CloudOperationException(operation + " 失败（HTTP " + status + "）", CloudOperationKind.RETRYABLE);
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(response.body());
        } catch (IOException ex) {
            throw new CloudOperationException(operation + " 返回非 JSON 响应", CloudOperationKind.RETRYABLE);
        }
        if (root == null) {
            throw new CloudOperationException(operation + " 返回空响应", CloudOperationKind.RETRYABLE);
        }
        String code = root.path("code").asText("");
        if (!"Success".equals(code)) {
            String message = root.path("msg").asText("");
            if ("AutoDL 创建部署".equals(operation) && "RecordNotFoundError".equals(code)
                    && message.contains("私有镜像不存在")) {
                throw new CloudOperationException("AutoDL 私有镜像不存在，请检查镜像 UUID 和所属账户", CloudOperationKind.REJECTED);
            }
            if (isDocumentedAbsence(response.body())) {
                throw new AutodlNotFoundException();
            }
            throw new CloudOperationException(operation + " 返回失败: code="
                    + safe(redact(code, token)) + " msg=" + safe(redact(message, token)),
                    CloudOperationKind.RETRYABLE);
        }
        return root;
    }

    /**
     * 只有明确指向“目标部署不存在”的资源级响应才算确认删除。
     * <p>
     * 路由/网关/接口层 not found（如 {"msg":"route not found"}）与非 JSON 404 一律不确认。
     */
    private boolean isDocumentedAbsence(String body) {
        if (body == null || body.isBlank()) {
            return false;
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (IOException ex) {
            return false;
        }
        if (root == null || !root.isObject()) {
            return false;
        }
        String code = root.path("code").asText("");
        String msg = root.path("msg").asText("");
        if (!looksNotFound(code) && !looksNotFound(msg)) {
            return false;
        }
        if (mentionsRouteOrGateway(code) || mentionsRouteOrGateway(msg)) {
            return false;
        }
        return mentionsDeploymentResource(code) || mentionsDeploymentResource(msg);
    }

    /** 路由/网关/接口层线索：这类 not found 不是资源级确认。 */
    private static boolean mentionsRouteOrGateway(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        String lower = value.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("route") || lower.contains("path") || lower.contains("endpoint")
                || lower.contains("gateway") || lower.contains("upstream")
                || lower.matches(".*\\b(api|interface)\\b.*")
                || value.contains("路由") || value.contains("接口") || value.contains("网关");
    }

    /** 明确指向部署资源：只有这类文案才可能构成资源级“不存在”。 */
    private static boolean mentionsDeploymentResource(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        return value.toLowerCase(java.util.Locale.ROOT).contains("deployment") || value.contains("部署");
    }

    /** 上游错误字段可能回显 Token，暴露或落日志前必须脱敏。 */
    private static String redact(String value, String token) {
        if (value == null || value.isEmpty() || token == null || token.isBlank()) {
            return value;
        }
        return value.replace(token, "***");
    }

    private static boolean looksNotFound(String message) {
        if (message == null) {
            return false;
        }
        String lower = message.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("not found") || lower.contains("notfound") || lower.contains("not_found")
                || lower.contains("not exist") || lower.contains("notexist") || message.contains("不存在");
    }

    private static String safe(String value) {
        if (value == null) {
            return "";
        }
        return value.length() > 200 ? value.substring(0, 200) : value;
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw rejected("AutoDL 默认配置缺失: " + field);
        }
        return value.trim();
    }

    private static void requireGpuNames(AutodlDeploymentSpec autodl) {
        boolean present = autodl.gpuNameSet() != null
                && autodl.gpuNameSet().stream().anyMatch(name -> name != null && !name.isBlank());
        if (!present) {
            throw rejected("AutoDL 默认配置缺失: gpuNameSet");
        }
    }

    private static void requirePositive(Integer value, String field) {
        if (value == null || value <= 0) {
            throw rejected("AutoDL 默认配置缺失: " + field);
        }
    }

    private static void requireRange(Integer from, Integer to, String field) {
        requirePositive(from, field + "From");
        requirePositive(to, field + "To");
        if (from > to) {
            throw rejected("AutoDL 默认配置非法: " + field + "From > " + field + "To");
        }
    }

    private static CloudOperationException rejected(String message) {
        return new CloudOperationException(message, CloudOperationKind.REJECTED);
    }

    /** 部署已不存在（官方返回 404 或错误码文案表明不存在）。 */
    static final class AutodlNotFoundException extends RuntimeException {
        AutodlNotFoundException() {
            super("AutoDL deployment not found");
        }
    }
}
