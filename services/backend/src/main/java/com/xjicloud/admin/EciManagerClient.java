package com.xjicloud.admin;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.admin.EciManagerCloudResourceConfigDtos.CloudResourceConfigView;
import com.xjicloud.admin.dto.AutoDlConnectionDtos.AutoDlConnectionResponse;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.EciManagerProperties;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

public class EciManagerClient {

    private final RestClient restClient;
    private final EciManagerProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public EciManagerClient(RestClient restClient, EciManagerProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    public EciManagerTaskResponse createTask(EciManagerTaskRequest request) {
        requireApiKey();
        return exchangeTask(() -> restClient.post()
                .uri("/api/v1/eci/tasks")
                .header("X-Api-Key", properties.apiKey().trim())
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(String.class));
    }

    public EciManagerTaskResponse getTask(UUID taskId) {
        requireApiKey();
        return exchangeTask(() -> restClient.get()
                .uri("/api/v1/eci/tasks/{id}", taskId)
                .header("X-Api-Key", properties.apiKey().trim())
                .retrieve()
                .body(String.class));
    }

    public EciManagerTaskResponse getTaskByClientRequestId(String clientRequestId) {
        requireApiKey();
        return exchangeTask(() -> restClient.get()
                .uri(builder -> builder.path("/api/v1/eci/tasks/by-client-request-id")
                        .queryParam("clientRequestId", clientRequestId).build())
                .header("X-Api-Key", properties.apiKey().trim())
                .retrieve().body(String.class));
    }

    public EciManagerTaskResponse cancelTask(UUID taskId) {
        requireApiKey();
        return exchangeTask(() -> restClient.post()
                .uri("/api/v1/eci/tasks/{id}/cancel", taskId)
                .header("X-Api-Key", properties.apiKey().trim())
                .retrieve()
                .body(String.class));
    }

    public void putRuntimeCredential(String resource, String accessKeyId, String accessKeySecret) {
        Map<String, String> body = Map.of(
                "resource", resource,
                "accessKeyId", accessKeyId,
                "accessKeySecret", accessKeySecret
        );
        exchangePut(body, resource, accessKeyId, accessKeySecret);
    }

    public TestResult testRuntimeCredential(String resource, String accessKeyId, String accessKeySecret) {
        Map<String, String> body = Map.of(
                "resource", resource,
                "accessKeyId", accessKeyId,
                "accessKeySecret", accessKeySecret
        );
        try {
            String responseBody = restClient.post()
                    .uri("/api/v1/eci/runtime-credentials/test")
                    .header("X-Api-Key", properties.apiKey().trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return parseTestResult(responseBody, resource, accessKeyId, accessKeySecret);
        } catch (BusinessException ex) {
            throw ex;
        } catch (ResourceAccessException ex) {
            throw new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY);
        } catch (RestClientResponseException ex) {
            throw mapResponseException(ex, resource, accessKeyId, accessKeySecret, true);
        } catch (Exception ex) {
            throw new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY);
        }
    }

    public CloudResourceConfigView getCloudResourceConfig() {
        requireApiKey();
        return exchangeCloudResourceConfig(() -> restClient.get()
                .uri("/api/v1/eci/runtime-config")
                .header("X-Api-Key", properties.apiKey().trim())
                .retrieve()
                .body(String.class));
    }

    public CloudResourceConfigView saveCloudResourceConfigSection(String section, Map<String, String> values) {
        requireApiKey();
        return exchangeCloudResourceConfig(() -> restClient.put()
                .uri("/api/v1/eci/runtime-config/{section}", section)
                .header("X-Api-Key", properties.apiKey().trim())
                .contentType(MediaType.APPLICATION_JSON)
                .body(values == null ? Map.of() : values)
                .retrieve()
                .body(String.class));
    }

    public CloudResourceConfigView resetCloudResourceConfigSection(String section) {
        requireApiKey();
        return exchangeCloudResourceConfig(() -> restClient.delete()
                .uri("/api/v1/eci/runtime-config/{section}", section)
                .header("X-Api-Key", properties.apiKey().trim())
                .retrieve()
                .body(String.class));
    }

    /** 从运行时配置读取 AutoDL API 地址。 */
    public AutoDlConnectionResponse getAutodlConnection() {
        AutodlConnectionDetails details = getAutodlConnectionDetails();
        return new AutoDlConnectionResponse(details.baseUrl());
    }

    /** 从运行时配置读取 AutoDL 地址及其来源，供诊断展示。 */
    public AutodlConnectionDetails getAutodlConnectionDetails() {
        return toAutodlConnectionDetails(getCloudResourceConfig());
    }

    /** 检查 8081 actuator 健康端点是否返回 2xx。 */
    public boolean isHealthy() {
        try {
            restClient.get()
                    .uri("/actuator/health")
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** 保存 AutoDL API 地址并通过 8081 运行时配置立即生效。 */
    public AutoDlConnectionResponse saveAutodlConnection(String baseUrl) {
        AutodlConnectionDetails details = toAutodlConnectionDetails(saveCloudResourceConfigSection(
                "autodl",
                Map.of("ECI_AUTODL_BASE_URL", baseUrl == null ? "" : baseUrl.trim())
        ));
        return new AutoDlConnectionResponse(details.baseUrl());
    }

    /** 将选用 Token 推送到 8081 当前 AutoDL 凭据。 */
    public void putAutodlToken(String token) {
        requireApiKey();
        Map<String, String> body = Map.of("resource", "AUTODL", "token", token);
        try {
            String responseBody = restClient.put()
                    .uri("/api/v1/eci/runtime-credentials")
                    .header("X-Api-Key", properties.apiKey().trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            validateSuccessBody(responseBody, "AUTODL", null, token);
        } catch (BusinessException ex) {
            throw ex;
        } catch (ResourceAccessException ex) {
            throw new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY);
        } catch (RestClientResponseException ex) {
            throw mapResponseException(ex, "AUTODL", null, token, false);
        } catch (Exception ex) {
            throw new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY);
        }
    }

    /** 使用已保存 Token 测通 AutoDL，并在响应中脱敏 Token。 */
    public TestResult testAutodlToken(String token) {
        requireApiKey();
        Map<String, String> body = Map.of("resource", "AUTODL", "token", token);
        try {
            String responseBody = restClient.post()
                    .uri("/api/v1/eci/runtime-credentials/test")
                    .header("X-Api-Key", properties.apiKey().trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return parseTestResult(responseBody, "AUTODL", null, token);
        } catch (BusinessException ex) {
            throw ex;
        } catch (ResourceAccessException ex) {
            throw new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY);
        } catch (RestClientResponseException ex) {
            throw mapResponseException(ex, "AUTODL", null, token, true);
        } catch (Exception ex) {
            throw new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY);
        }
    }

    /** 从完整运行时配置视图中取出 AutoDL 地址及其来源。 */
    private AutodlConnectionDetails toAutodlConnectionDetails(CloudResourceConfigView view) {
        if (view == null || view.autodl() == null || view.autodl().fields() == null) {
            throw new BusinessException("eci-manager 返回的 AutoDL 配置不完整", HttpStatus.BAD_GATEWAY);
        }
        for (EciManagerCloudResourceConfigDtos.CloudResourceConfigField field : view.autodl().fields()) {
            if ("ECI_AUTODL_BASE_URL".equals(field.key())) {
                String baseUrl = field.value() == null ? "" : field.value();
                String source = field.source() == null || field.source().isBlank() ? "missing" : field.source();
                return new AutodlConnectionDetails(baseUrl, source);
            }
        }
        throw new BusinessException("eci-manager 返回的 AutoDL 配置缺少 API 地址", HttpStatus.BAD_GATEWAY);
    }

    private void exchangePut(Map<String, String> body, String resource, String accessKeyId, String accessKeySecret) {
        try {
            String responseBody = restClient.put()
                    .uri("/api/v1/eci/runtime-credentials")
                    .header("X-Api-Key", properties.apiKey().trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            validateSuccessBody(responseBody, resource, accessKeyId, accessKeySecret);
        } catch (BusinessException ex) {
            throw ex;
        } catch (ResourceAccessException ex) {
            throw new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY);
        } catch (RestClientResponseException ex) {
            throw mapResponseException(ex, resource, accessKeyId, accessKeySecret, false);
        } catch (Exception ex) {
            throw new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY);
        }
    }

    private void validateSuccessBody(String responseBody, String resource, String accessKeyId, String accessKeySecret) {
        EciEnvelope envelope = parseEnvelope(responseBody);
        if (envelope != null && !envelope.success()) {
            throw new BusinessException("eci-manager 应用失败: resource=" + resource, HttpStatus.BAD_GATEWAY);
        }
    }

    private EciManagerTaskResponse exchangeTask(Supplier<String> request) {
        try {
            String responseBody = request.get();
            if (responseBody == null || responseBody.isBlank()) {
                throw new BusinessException("eci-manager 返回空响应", HttpStatus.BAD_GATEWAY);
            }
            JsonNode envelope = objectMapper.readTree(responseBody);
            if (!envelope.path("success").asBoolean(false)) {
                throw new BusinessException("eci-manager 训练任务请求失败", HttpStatus.BAD_GATEWAY);
            }
            JsonNode data = envelope.path("data");
            UUID id = UUID.fromString(data.path("id").asText());
            String status = data.path("status").asText();
            if (status.isBlank()) {
                throw new BusinessException("eci-manager 返回的任务状态为空", HttpStatus.BAD_GATEWAY);
            }
            return new EciManagerTaskResponse(
                    id,
                    status,
                    optionalText(data, "instanceStatus"),
                    optionalText(data, "cloudStatus"),
                    optionalText(data, "statusReason"),
                    data.path("cleanupConfirmed").asBoolean(false),
                    optionalText(data, "failureReason")
            );
        } catch (BusinessException ex) {
            throw ex;
        } catch (ResourceAccessException ex) {
            throw new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY);
        } catch (RestClientResponseException ex) {
            throw new BusinessException("eci-manager 训练任务请求失败", HttpStatus.BAD_GATEWAY);
        } catch (Exception ex) {
            throw new BusinessException("eci-manager 返回无效响应", HttpStatus.BAD_GATEWAY);
        }
    }

    private CloudResourceConfigView exchangeCloudResourceConfig(Supplier<String> request) {
        try {
            String responseBody = request.get();
            if (responseBody == null || responseBody.isBlank()) {
                throw new BusinessException("eci-manager 返回空响应", HttpStatus.BAD_GATEWAY);
            }
            EciEnvelope envelope = parseEnvelope(responseBody);
            if (envelope == null) {
                throw new BusinessException("eci-manager 返回无效响应", HttpStatus.BAD_GATEWAY);
            }
            if (!envelope.success()) {
                throw new BusinessException("eci-manager 云资源配置请求失败", HttpStatus.BAD_GATEWAY);
            }
            JsonNode data = envelope.data();
            if (data == null || data.isNull()) {
                throw new BusinessException("eci-manager 返回空响应", HttpStatus.BAD_GATEWAY);
            }
            return objectMapper.treeToValue(data, CloudResourceConfigView.class);
        } catch (BusinessException ex) {
            throw ex;
        } catch (ResourceAccessException ex) {
            throw new BusinessException("eci-manager 不可达", HttpStatus.BAD_GATEWAY);
        } catch (RestClientResponseException ex) {
            throw mapResponseException(ex, "cloud-resource-config", null, null, true);
        } catch (Exception ex) {
            throw new BusinessException("eci-manager 返回无效响应", HttpStatus.BAD_GATEWAY);
        }
    }

    private void requireApiKey() {
        if (!properties.hasApiKey()) {
            throw new BusinessException("eci-manager API key 未配置", HttpStatus.BAD_GATEWAY);
        }
    }

    private String optionalText(JsonNode object, String field) {
        JsonNode value = object.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private TestResult parseTestResult(String responseBody, String resource, String accessKeyId, String accessKeySecret) {
        EciEnvelope envelope = parseEnvelope(responseBody);
        if (envelope == null || !envelope.success()) {
            String message = envelope != null ? envelope.message() : null;
            throw new BusinessException(
                    message != null && !message.isBlank()
                            ? sanitize(message, accessKeyId, accessKeySecret)
                            : "eci-manager 应用失败: resource=" + resource,
                    HttpStatus.BAD_GATEWAY
            );
        }
        JsonNode data = envelope.data();
        boolean ok = data != null && data.path("ok").asBoolean(false);
        String detail = data != null ? data.path("detail").asText("") : "";
        return new TestResult(ok, sanitize(detail, accessKeyId, accessKeySecret));
    }

    private BusinessException mapResponseException(
            RestClientResponseException ex,
            String resource,
            String accessKeyId,
            String accessKeySecret,
            boolean testCall
    ) {
        int status = ex.getStatusCode().value();
        EciEnvelope envelope = parseEnvelope(ex.getResponseBodyAsString());
        String remoteMessage = envelope != null ? envelope.message() : null;
        remoteMessage = sanitize(remoteMessage, accessKeyId, accessKeySecret);

        if (status == HttpStatus.UNAUTHORIZED.value()) {
            return new BusinessException("eci-manager 拒绝 X-Api-Key", HttpStatus.BAD_GATEWAY);
        }
        if (status == HttpStatus.NOT_FOUND.value()) {
            return new BusinessException("eci-manager 接口不可用", HttpStatus.BAD_GATEWAY);
        }
        if (status == HttpStatus.BAD_REQUEST.value()) {
            if (remoteMessage != null && !remoteMessage.isBlank()) {
                return new BusinessException(remoteMessage, HttpStatus.BAD_REQUEST);
            }
            if (testCall) {
                return new BusinessException("eci-manager 拒绝请求: resource=" + resource, HttpStatus.BAD_REQUEST);
            }
            return new BusinessException("eci-manager 拒绝请求: resource=" + resource, HttpStatus.BAD_REQUEST);
        }
        StringBuilder message = new StringBuilder("eci-manager 应用失败: resource=").append(resource);
        if (status >= 500) {
            message.append(", status=").append(status);
        }
        if (remoteMessage != null && !remoteMessage.isBlank()) {
            message.append(", message=").append(remoteMessage);
        }
        return new BusinessException(message.toString(), HttpStatus.BAD_GATEWAY);
    }

    private EciEnvelope parseEnvelope(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(body, EciEnvelope.class);
        } catch (IOException ex) {
            return null;
        }
    }

    /** 脱敏 eci-manager 消息中的 AccessKey、Secret 和服务 API Key。 */
    private String sanitize(String value, String accessKeyId, String accessKeySecret) {
        if (value == null) {
            return null;
        }
        String sanitized = value;
        if (accessKeySecret != null && !accessKeySecret.isBlank() && sanitized.contains(accessKeySecret)) {
            sanitized = sanitized.replace(accessKeySecret, "***");
        }
        if (accessKeyId != null && accessKeyId.length() >= 8 && sanitized.contains(accessKeyId)) {
            sanitized = sanitized.replace(accessKeyId, CloudAccessKeyService.maskAccessKey(accessKeyId));
        }
        String apiKey = properties.apiKey();
        if (apiKey != null && !apiKey.isBlank() && sanitized.contains(apiKey)) {
            sanitized = sanitized.replace(apiKey, "***");
        }
        return sanitized;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EciEnvelope(boolean success, String message, JsonNode data) {
    }

    /** 测通结果只保留状态和已脱敏详情。 */
    public record TestResult(boolean ok, String detail) {
    }

    /** 8081 当前 AutoDL 地址及其来源。 */
    public record AutodlConnectionDetails(String baseUrl, String source) {
    }
}

@Configuration
class EciManagerClientConfig {

    @Bean
    RestClient eciManagerRestClient(EciManagerProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) properties.connectTimeout().toMillis());
        factory.setReadTimeout((int) properties.readTimeout().toMillis());
        String baseUrl = properties.baseUrl().trim().replaceAll("/+$", "");
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }

    @Bean
    EciManagerClient eciManagerClient(RestClient eciManagerRestClient, EciManagerProperties properties) {
        return new EciManagerClient(eciManagerRestClient, properties);
    }
}
