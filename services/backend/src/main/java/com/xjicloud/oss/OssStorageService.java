package com.xjicloud.oss;

import com.xjicloud.admin.CloudAccessKey;
import com.xjicloud.admin.CloudAccessKeyRepository;
import com.xjicloud.admin.OssAccessCredentialService;
import com.xjicloud.config.OssProperties;
import com.xjicloud.config.SystemConfig;
import com.xjicloud.config.SystemConfigRepository;
import jakarta.annotation.PostConstruct;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@Service
public class OssStorageService {

    private static final Logger log = LoggerFactory.getLogger(OssStorageService.class);

    public static final String KEY_ENDPOINT = "oss.endpoint";
    public static final String KEY_ECI_ENDPOINT = "oss.eci-endpoint";
    public static final String KEY_AUTODL_ENDPOINT = "oss.autodl-endpoint";
    public static final String KEY_REGION = "oss.region";
    public static final String KEY_BUCKET = "oss.bucket";
    public static final String KEY_ACCESS_KEY = "oss.access-key";
    public static final String KEY_SECRET_KEY = "oss.secret-key";
    public static final String KEY_PATH_STYLE = "oss.path-style-access";

    private final OssProperties defaults;
    private final SystemConfigRepository systemConfigRepository;
    private final CloudAccessKeyRepository cloudAccessKeyRepository;
    private volatile OssRuntimeConfig runtimeConfig;
    private volatile S3Client s3Client;
    private volatile S3Presigner s3Presigner;

    public OssStorageService(
            OssProperties defaults,
            SystemConfigRepository systemConfigRepository,
            CloudAccessKeyRepository cloudAccessKeyRepository
    ) {
        this.defaults = defaults;
        this.systemConfigRepository = systemConfigRepository;
        this.cloudAccessKeyRepository = cloudAccessKeyRepository;
    }

    @PostConstruct
    public void init() {
        reloadClients();
    }

    public synchronized void reloadClients() {
        installRuntime(buildRuntime(loadRuntimeConfig()));
    }

    /** 使用当前 endpoint/bucket 等设置热切换到指定 Key，不修改 SystemConfig。 */
    public synchronized void applyCredential(String accessKey, String secretKey) {
        OssRuntimeConfig current = runtimeConfig == null ? loadRuntimeConfig() : runtimeConfig;
        OssRuntimeConfig next = new OssRuntimeConfig(
                current.endpoint(),
                current.eciEndpoint(),
                current.autodlEndpoint(),
                current.region(),
                current.bucket(),
                accessKey,
                secretKey,
                current.pathStyleAccess(),
                current.presignExpirationMinutes()
        );
        installRuntime(buildRuntime(next));
    }

    /** 先构建完整候选客户端，成功后再替换当前引用，失败时保留旧客户端。 */
    private RuntimeClients buildRuntime(OssRuntimeConfig config) {
        String sdkEndpoint = normalizeEndpointForSdk(config.endpoint());
        String sdkHost = extractHostFromEndpoint(sdkEndpoint);
        if (sdkHost == null || sdkHost.isBlank()) {
            throw new IllegalStateException("OSS endpoint 无效: " + config.endpoint());
        }
        Region sdkRegion = resolveSdkRegion(sdkEndpoint, config.region());
        boolean pathStyleForSdk = resolvePathStyleForSdk(sdkEndpoint, config.pathStyleAccess());
        log.info("OSS S3 client: endpoint={}, region={}, bucket={}, pathStyle={}",
                sdkEndpoint, sdkRegion, config.bucket(), pathStyleForSdk);
        AwsBasicCredentials credentials = AwsBasicCredentials.create(config.accessKey(), config.secretKey());
        // 阿里云 OSS + AWS SDK：须关闭 chunked encoding，见官方兼容文档
        S3Configuration s3Configuration = S3Configuration.builder()
                .pathStyleAccessEnabled(pathStyleForSdk)
                .chunkedEncodingEnabled(false)
                .build();
        S3Client nextClient = S3Client.builder()
                .endpointOverride(URI.create(sdkEndpoint))
                .region(sdkRegion)
                .credentialsProvider(StaticCredentialsProvider.create(credentials))
                .serviceConfiguration(s3Configuration)
                .build();
        try {
            S3Presigner nextPresigner = S3Presigner.builder()
                    .endpointOverride(URI.create(sdkEndpoint))
                    .region(sdkRegion)
                    .credentialsProvider(StaticCredentialsProvider.create(credentials))
                    .serviceConfiguration(s3Configuration)
                    .build();
            return new RuntimeClients(config, nextClient, nextPresigner);
        } catch (RuntimeException ex) {
            nextClient.close();
            throw ex;
        }
    }

    /** 原子替换运行时配置和客户端，并在替换后关闭旧客户端。 */
    private synchronized void installRuntime(RuntimeClients next) {
        S3Client oldClient = s3Client;
        S3Presigner oldPresigner = s3Presigner;
        runtimeConfig = next.config();
        s3Client = next.client();
        s3Presigner = next.presigner();
        if (oldPresigner != null) {
            oldPresigner.close();
        }
        if (oldClient != null) {
            oldClient.close();
        }
    }

    public synchronized OssRuntimeConfig getRuntimeConfig() {
        return runtimeConfig;
    }

    public synchronized Map<String, String> getPublicConfig() {
        Map<String, String> map = new HashMap<>();
        map.put("endpoint", runtimeConfig.endpoint());
        map.put("eciEndpoint", runtimeConfig.eciEndpoint());
        map.put("autodlEndpoint", runtimeConfig.autodlEndpoint());
        map.put("region", runtimeConfig.region());
        map.put("bucket", runtimeConfig.bucket());
        map.put("accessKeyConfigured", String.valueOf(hasCredential(runtimeConfig.accessKey())));
        map.put("accessKeyHint", mask(runtimeConfig.accessKey()));
        map.put("secretKeyConfigured", String.valueOf(hasCredential(runtimeConfig.secretKey())));
        map.put("pathStyleAccess", String.valueOf(runtimeConfig.pathStyleAccess()));
        return map;
    }

    @Transactional
    public void updateConfig(Map<String, String> values, String updatedBy) {
        String endpoint = normalizeEndpointForSdk(values.get("endpoint"));
        String eciEndpoint = normalizeEndpointForSdk(values.get("eciEndpoint"));
        String autodlEndpoint = normalizeEndpointForSdk(values.get("autodlEndpoint"));
        saveConfig(KEY_ENDPOINT, endpoint, updatedBy, false);
        saveConfig(KEY_ECI_ENDPOINT, eciEndpoint, updatedBy, values.containsKey("eciEndpoint"));
        saveConfig(KEY_AUTODL_ENDPOINT, autodlEndpoint, updatedBy, values.containsKey("autodlEndpoint"));
        saveConfig(KEY_REGION, values.get("region"), updatedBy);
        saveConfig(KEY_BUCKET, values.get("bucket"), updatedBy);
        if (shouldPersistCredential(values.get("accessKey"))) {
            saveConfig(KEY_ACCESS_KEY, values.get("accessKey"), updatedBy);
        }
        if (shouldPersistCredential(values.get("secretKey"))) {
            saveConfig(KEY_SECRET_KEY, values.get("secretKey"), updatedBy);
        }
        if (values.containsKey("pathStyleAccess")) {
            saveConfig(KEY_PATH_STYLE, values.get("pathStyleAccess"), updatedBy);
        }
        reloadClients();
    }

    /** 使用当前选用凭据测试公网路径。 */
    public void testConnection() {
        testConnection(runtimeConfig.accessKey(), runtimeConfig.secretKey());
    }

    /** 使用指定凭据测试当前公网 endpoint/bucket，不改变正在使用的客户端。 */
    public void testConnection(String accessKey, String secretKey) {
        if (isMaskedCredential(accessKey)) {
            throw new IllegalStateException(
                    "OSS Access Key 无效（可能曾被脱敏值覆盖）。请重新输入完整的 Access Key 和 Secret Key 后点击保存。"
            );
        }
        OssRuntimeConfig current = runtimeConfig == null ? loadRuntimeConfig() : runtimeConfig;
        OssRuntimeConfig testConfig = new OssRuntimeConfig(
                current.endpoint(),
                current.eciEndpoint(),
                current.autodlEndpoint(),
                current.region(),
                current.bucket(),
                accessKey,
                secretKey,
                current.pathStyleAccess(),
                current.presignExpirationMinutes()
        );
        RuntimeClients clients = buildRuntime(testConfig);
        try {
            clients.client().listObjectsV2(ListObjectsV2Request.builder()
                    .bucket(testConfig.bucket())
                    .maxKeys(1)
                    .build());
        } catch (S3Exception ex) {
            if (ex.statusCode() == 403) {
                throw new IllegalStateException(
                        "OSS 鉴权失败（403）。请确认 Access Key / Secret Key 为 RAM 用户的完整明文，并重新保存。"
                        + " 详情: " + ex.awsErrorDetails().errorMessage(),
                        ex
                );
            }
            throw ex;
        } catch (SdkClientException ex) {
            String sdkEndpoint = normalizeEndpointForSdk(testConfig.endpoint());
            boolean pathStyleForSdk = resolvePathStyleForSdk(sdkEndpoint, testConfig.pathStyleAccess());
            String hostHint = resolveRequestHost(testConfig.bucket(), sdkEndpoint, pathStyleForSdk);
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            throw new IllegalStateException(
                    "OSS 连接失败，请检查 endpoint/密钥及服务器 DNS。请求主机: " + hostHint + "，原因: " + cause.getMessage(),
                    ex
            );
        } finally {
            clients.presigner().close();
            clients.client().close();
        }
    }

    public synchronized String presignPutUrl(String ossKey, String contentType) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(runtimeConfig.bucket())
                .key(ossKey)
                .contentType(contentType)
                .build();
        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(runtimeConfig.presignExpirationMinutes()))
                .putObjectRequest(putObjectRequest)
                .build();
        PresignedPutObjectRequest presigned = s3Presigner.presignPutObject(presignRequest);
        return presigned.url().toString();
    }

    public synchronized String presignGetUrl(String ossKey) {
        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(runtimeConfig.presignExpirationMinutes()))
                .getObjectRequest(builder -> builder.bucket(runtimeConfig.bucket()).key(ossKey))
                .build();
        PresignedGetObjectRequest presigned = s3Presigner.presignGetObject(presignRequest);
        return presigned.url().toString();
    }

    /** Deletes the objects listed under a non-empty prefix, failing on partial errors. */
    public synchronized void deletePrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) return;
        String token = null;
        do {
            ListObjectsV2Response page = s3Client.listObjectsV2(ListObjectsV2Request.builder()
                    .bucket(runtimeConfig.bucket()).prefix(prefix).continuationToken(token).maxKeys(1000).build());
            List<ObjectIdentifier> keys = page.contents().stream()
                    .map(item -> ObjectIdentifier.builder().key(item.key()).build()).toList();
            if (!keys.isEmpty()) {
                DeleteObjectsResponse result = s3Client.deleteObjects(DeleteObjectsRequest.builder()
                        .bucket(runtimeConfig.bucket()).delete(builder -> builder.objects(keys)).build());
                if (result.hasErrors()) throw new IllegalStateException("OSS 部分对象删除失败");
            }
            token = Boolean.TRUE.equals(page.isTruncated()) ? page.nextContinuationToken() : null;
            if (Boolean.TRUE.equals(page.isTruncated()) && (token == null || token.isBlank())) {
                throw new IllegalStateException("OSS 分页标记缺失");
            }
        } while (token != null);
    }

    /** Builds project-scoped dataset storage keys. */
    public String buildDatasetPrefix(UUID projectId, UUID datasetId) {
        return "projects/" + projectId + "/datasets/" + datasetId + "/";
    }

    public String buildDatasetImageKey(UUID projectId, UUID datasetId, String archivedName) {
        return buildDatasetPrefix(projectId, datasetId) + "images/" + archivedName;
    }

    /** 本次执行的训练产物路径：按执行身份隔离，旧执行产物不能成为新执行的证据或交付物。 */
    public String buildOutputKey(UUID projectId, UUID datasetId, UUID jobId, String executionId) {
        return buildDatasetPrefix(projectId, datasetId) + "jobs/" + jobId + "/" + executionId + "/model.ply";
    }

    private OssRuntimeConfig loadRuntimeConfig() {
        CredentialPair current = currentOssCredential();
        return new OssRuntimeConfig(
                getConfigValue(KEY_ENDPOINT, defaults.endpoint()),
                emptyIfNull(getConfigValueIncludingBlank(KEY_ECI_ENDPOINT, defaults.eciEndpoint())),
                emptyIfNull(getConfigValueIncludingBlank(KEY_AUTODL_ENDPOINT, defaults.autodlEndpoint())),
                getConfigValue(KEY_REGION, defaults.region()),
                getConfigValue(KEY_BUCKET, defaults.bucket()),
                current == null ? getConfigValue(KEY_ACCESS_KEY, defaults.accessKey()) : current.accessKey(),
                current == null ? getConfigValue(KEY_SECRET_KEY, defaults.secretKey()) : current.secretKey(),
                Boolean.parseBoolean(getConfigValue(KEY_PATH_STYLE, String.valueOf(defaults.pathStyleAccess()))),
                defaults.presignExpirationMinutes()
        );
    }

    /** 生产运行时统一使用空字符串表示未配置的专用 endpoint。 */
    private static String emptyIfNull(String value) {
        return value == null ? "" : value;
    }

    /** 解析当前 OSS Access Credential；缺失或不完整时回退旧 platform SystemConfig。 */
    private CredentialPair currentOssCredential() {
        String rawId = systemConfigRepository.findById(OssAccessCredentialService.OSS_CURRENT_CONFIG_KEY)
                .map(SystemConfig::getConfigValue)
                .map(String::trim)
                .orElse("");
        if (rawId.isBlank()) {
            return null;
        }
        UUID id;
        try {
            id = UUID.fromString(rawId);
        } catch (IllegalArgumentException ex) {
            return null;
        }
        return cloudAccessKeyRepository.findById(id)
                .filter(CloudAccessKey::isBoundToOss)
                .filter(key -> hasCredential(key.getAccessKeyId()) && hasCredential(key.getSecret()))
                .map(key -> new CredentialPair(key.getAccessKeyId(), key.getSecret()))
                .orElse(null);
    }

    private String getConfigValue(String key, String fallback) {
        return systemConfigRepository.findById(key)
                .map(SystemConfig::getConfigValue)
                .filter(value -> !value.isBlank())
                .orElse(fallback);
    }

    /** 可选 endpoint 的空字符串是显式值，用于表示回退公网而不是继续落回环境默认。 */
    private String getConfigValueIncludingBlank(String key, String fallback) {
        return systemConfigRepository.findById(key)
                .map(SystemConfig::getConfigValue)
                .orElse(fallback);
    }

    private void saveConfig(String key, String value, String updatedBy) {
        saveConfig(key, value, updatedBy, false);
    }

    private void saveConfig(String key, String value, String updatedBy, boolean persistBlank) {
        if (value == null || (value.isBlank() && !persistBlank)) {
            return;
        }
        SystemConfig config = systemConfigRepository.findById(key).orElseGet(SystemConfig::new);
        config.setConfigKey(key);
        config.setConfigValue(value.trim());
        config.setUpdatedAt(java.time.Instant.now());
        systemConfigRepository.save(config);
    }

    private String mask(String value) {
        if (value == null || value.length() <= 4) {
            return "****";
        }
        return value.substring(0, 2) + "****" + value.substring(value.length() - 2);
    }

    private static boolean hasCredential(String value) {
        return value != null && !value.isBlank();
    }

    private static boolean isMaskedCredential(String value) {
        return value != null && value.contains("****");
    }

    private static boolean shouldPersistCredential(String value) {
        return hasCredential(value) && !isMaskedCredential(value);
    }

    /**
     * 阿里云 OSS + AWS SDK：endpoint 用 oss-cn-{region}.aliyuncs.com（勿加 s3. 前缀）。
     * virtual-hosted 下 SDK 会拼成 {bucket}.oss-cn-{region}.aliyuncs.com；
     * 若 endpoint 为 s3.oss-...，SDK 会错误解析成 {bucket}.s3. 导致 DNS 失败。
     */
    static String normalizeEndpointForSdk(String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            return endpoint;
        }
        String trimmed = endpoint.trim();
        if (!trimmed.contains("aliyuncs.com")) {
            return trimmed;
        }
        String scheme = trimmed.contains("://") ? trimmed.substring(0, trimmed.indexOf("://")) : "https";
        String host = trimmed.contains("://") ? trimmed.substring(trimmed.indexOf("://") + 3) : trimmed;
        while (host.startsWith("/")) {
            host = host.substring(1);
        }
        host = host.replaceAll("/+$", "");
        if (host.startsWith("s3.")) {
            host = host.substring(3);
        }
        return scheme + "://" + host;
    }

    static String extractHostFromEndpoint(String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            return null;
        }
        String host = endpoint.contains("://") ? endpoint.substring(endpoint.indexOf("://") + 3) : endpoint;
        while (host.startsWith("/")) {
            host = host.substring(1);
        }
        int slash = host.indexOf('/');
        if (slash >= 0) {
            host = host.substring(0, slash);
        }
        return host.isBlank() ? null : host;
    }

    static boolean resolvePathStyleForSdk(String sdkEndpoint, boolean configuredPathStyle) {
        if (sdkEndpoint != null && sdkEndpoint.contains("aliyuncs.com")) {
            return false;
        }
        return configuredPathStyle;
    }

    static String resolveRequestHost(String bucket, String sdkEndpoint, boolean pathStyleAccess) {
        String host = extractHostFromEndpoint(sdkEndpoint);
        if (host == null || host.isBlank()) {
            return sdkEndpoint;
        }
        if (pathStyleAccess) {
            return host;
        }
        return bucket + "." + host;
    }

    private static Region resolveSdkRegion(String sdkEndpoint, String configuredRegion) {
        if (sdkEndpoint != null && sdkEndpoint.contains("aliyuncs.com")) {
            return Region.AWS_GLOBAL;
        }
        if (configuredRegion != null && !configuredRegion.isBlank()) {
            return Region.of(configuredRegion.trim());
        }
        return Region.US_EAST_1;
    }

    /** 候选客户端和对应运行时配置，用于先构建后替换。 */
    private record RuntimeClients(OssRuntimeConfig config, S3Client client, S3Presigner presigner) {
    }

    /** 当前 OSS Key/Secret 对，仅用于构建客户端。 */
    private record CredentialPair(String accessKey, String secretKey) {
    }
}
