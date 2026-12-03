package com.xjicloud.eci.credential;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.function.Supplier;

/**
 * AutoDL 私有云弹性部署只读探针：POST {@value #DEPLOYMENT_LIST_PATH} 只列一页部署，不创建计费资源。
 * <p>
 * 每次调用都使用传入的当前 Token，不在实例内缓存 Token。
 */
public class HttpAutodlCredentialProbe implements AutodlCredentialProbe {

    /** 官方「获取部署列表」接口。 */
    static final String DEPLOYMENT_LIST_PATH = "/api/v1/dev/deployment/list";

    private static final String REQUEST_BODY = "{\"page_index\":1,\"page_size\":1}";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    private final Supplier<String> baseUrlSupplier;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public HttpAutodlCredentialProbe(String baseUrl, ObjectMapper objectMapper) {
        this(() -> baseUrl, objectMapper);
    }

    public HttpAutodlCredentialProbe(Supplier<String> baseUrlSupplier, ObjectMapper objectMapper) {
        this.baseUrlSupplier = baseUrlSupplier == null ? () -> "" : baseUrlSupplier;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    }

    @Override
    public void probeToken(String token) {
        String configuredBaseUrl = baseUrlSupplier.get();
        String baseUrl = configuredBaseUrl == null ? "" : configuredBaseUrl.trim();
        if (baseUrl.isEmpty()) {
            throw new IllegalStateException("AutoDL 服务地址未配置，不能测通");
        }
        HttpResponse<String> response;
        try {
            response = httpClient.send(listRequest(baseUrl, token), HttpResponse.BodyHandlers.ofString());
        } catch (IOException ex) {
            throw new IllegalStateException("AutoDL 连接失败，请检查服务地址与网络: " + ex.getMessage(), ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("AutoDL 探测被中断", ex);
        }
        int status = response.statusCode();
        if (status == 401 || status == 403) {
            throw new IllegalStateException("AutoDL Token 无效或权限不足（HTTP " + status + "）");
        }
        if (status < 200 || status >= 300) {
            throw new IllegalStateException("AutoDL 探测失败（HTTP " + status + "）");
        }
        requireSuccessCode(response.body(), token);
    }

    private HttpRequest listRequest(String baseUrl, String token) {
        String url = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return HttpRequest.newBuilder(URI.create(url + DEPLOYMENT_LIST_PATH))
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(REQUEST_BODY))
                .build();
    }

    /** 官方约定 {@code code=Success} 才算成功；失败响应也可能带 HTTP 200。 */
    private void requireSuccessCode(String body, String token) {
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (IOException ex) {
            throw new IllegalStateException("AutoDL 返回非 JSON 响应", ex);
        }
        if (root == null) {
            throw new IllegalStateException("AutoDL 返回空响应");
        }
        if (!"Success".equals(root.path("code").asText())) {
            // 上游错误字段可能回显 Token，暴露前必须脱敏。
            throw new IllegalStateException("AutoDL 返回失败: code="
                    + redact(root.path("code").asText(""), token)
                    + " msg=" + redact(root.path("msg").asText(""), token));
        }
    }

    /** 把当前/草稿 Token 从上游错误字段里脱敏。 */
    static String redact(String value, String token) {
        if (value == null || value.isEmpty() || token == null || token.isBlank()) {
            return value;
        }
        return value.replace(token, "***");
    }
}
