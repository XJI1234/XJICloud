package com.xjicloud.admin;

import com.xjicloud.admin.dto.OssAccessCredentialDtos.CreateOssAccessCredentialRequest;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialListResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialSelectResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialTestResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.RenameOssAccessCredentialRequest;
import com.xjicloud.admin.dto.OssSyncStatus;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialResponse;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.SystemConfig;
import com.xjicloud.config.SystemConfigRepository;
import com.xjicloud.oss.OssRuntimeConfig;
import com.xjicloud.oss.OssStorageService;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 独立 OSS Access Credential 边界；旧通用云密钥接口不经过本服务。 */
@Service
public class OssAccessCredentialService {

    public static final String OSS_CURRENT_CONFIG_KEY = "cloud.current-access-key-id.OSS";

    private final CloudAccessKeyRepository repository;
    private final SystemConfigRepository systemConfigRepository;
    private final OssStorageService ossStorageService;
    private final EciManagerClient eciManagerClient;

    public OssAccessCredentialService(
            CloudAccessKeyRepository repository,
            SystemConfigRepository systemConfigRepository,
            OssStorageService ossStorageService,
            EciManagerClient eciManagerClient
    ) {
        this.repository = repository;
        this.systemConfigRepository = systemConfigRepository;
        this.ossStorageService = ossStorageService;
        this.eciManagerClient = eciManagerClient;
    }

    /** 返回仅绑定 OSS 的凭据，并标记当前选用项。 */
    public OssAccessCredentialListResponse list() {
        UUID currentId = readCurrentId();
        List<OssAccessCredentialResponse> items = repository
                .findAllByResourceOrderByCreatedAtDesc(CloudResource.OSS)
                .stream()
                .filter(OssAccessCredentialService::isOssOnly)
                .map(key -> toResponse(key, currentId))
                .toList();
        return new OssAccessCredentialListResponse(currentId, items);
    }

    /** 新增 OSS 凭据但不自动切换当前项。 */
    @Transactional
    public OssAccessCredentialResponse create(CreateOssAccessCredentialRequest request) {
        String name = requireText(request.name(), "名称不能为空", 128, "名称长度不能超过 128");
        String accessKeyId = requireCredential(
                request.accessKeyId(),
                "accessKeyId 不能为空",
                128,
                "accessKeyId 长度不能超过 128"
        );
        String secret = requireCredential(
                request.accessKeySecret(),
                "accessKeySecret 不能为空",
                512,
                "accessKeySecret 长度不能超过 512"
        );
        if (repository.existsByName(name)) {
            throw new BusinessException("OSS Access Credential 名称已存在", HttpStatus.CONFLICT);
        }
        CloudAccessKey key = new CloudAccessKey();
        key.setName(name);
        key.setAccessKeyId(accessKeyId);
        key.setSecret(secret);
        key.setLabel("");
        key.setResources(EnumSet.of(CloudResource.OSS));
        Instant now = Instant.now();
        key.setCreatedAt(now);
        key.setUpdatedAt(now);
        return toResponse(repository.save(key), readCurrentId());
    }

    /** 仅修改 OSS 凭据名称，Key/Secret 保持原值。 */
    @Transactional
    public OssAccessCredentialResponse rename(UUID id, RenameOssAccessCredentialRequest request) {
        CloudAccessKey key = requireOssKey(id);
        String name = requireText(request.name(), "名称不能为空", 128, "名称长度不能超过 128");
        if (repository.existsByNameAndIdNot(name, id)) {
            throw new BusinessException("OSS Access Credential 名称已存在", HttpStatus.CONFLICT);
        }
        key.setName(name);
        key.setUpdatedAt(Instant.now());
        return toResponse(repository.save(key), readCurrentId());
    }

    /** 删除非当前 OSS 凭据；当前凭据必须保持可用。 */
    @Transactional
    public void delete(UUID id) {
        CloudAccessKey key = requireOssKey(id);
        if (id.equals(readCurrentId())) {
            throw new BusinessException("不能删除当前选用的 OSS Access Credential", HttpStatus.CONFLICT);
        }
        repository.delete(key);
    }

    /** 选用 OSS 凭据：先热更新 8080，再记录当前项并同步 8081。 */
    public OssAccessCredentialSelectResponse select(UUID id) {
        CloudAccessKey key = requireCompleteOssKey(id);
        ossStorageService.applyCredential(key.getAccessKeyId(), key.getSecret());
        persistCurrentId(id);
        OssSyncStatus sync = syncToEciManager(key);
        return new OssAccessCredentialSelectResponse(
                key.getId(),
                key.getName(),
                CloudAccessKeyService.maskAccessKey(key.getAccessKeyId()),
                true,
                key.getUpdatedAt(),
                sync
        );
    }

    /** 使用已保存凭据测试 8080 公网 OSS 路径。 */
    public OssAccessCredentialTestResponse test(UUID id) {
        CloudAccessKey key = requireCompleteOssKey(id);
        ossStorageService.testConnection(key.getAccessKeyId(), key.getSecret());
        return new OssAccessCredentialTestResponse(
                true,
                CloudAccessKeyService.maskAccessKey(key.getAccessKeyId()),
                "OSS 公网连接成功"
        );
    }

    /** 按当前选用凭据重试 8081 同步，供普通保存复用。 */
    public OssSyncStatus syncCurrentCredential() {
        UUID currentId = readCurrentId();
        if (currentId == null) {
            return new OssSyncStatus(false, false, false, "当前未选用 OSS Access Credential");
        }
        return repository.findById(currentId)
                .filter(key -> key.getResources().contains(CloudResource.OSS))
                .filter(this::hasCompletePair)
                .map(this::syncToEciManager)
                .orElseGet(() -> new OssSyncStatus(false, false, false, "当前 OSS Access Credential 不可用"));
    }

    /** 将当前 Bucket、Region 和所选 Key 分别同步到 8081，并保留部分成功信息。 */
    private OssSyncStatus syncToEciManager(CloudAccessKey key) {
        OssRuntimeConfig config = ossStorageService.getRuntimeConfig();
        boolean configSynced = false;
        boolean credentialSynced = false;
        String configError = null;
        String credentialError = null;
        try {
            eciManagerClient.saveCloudResourceConfigSection("oss", syncConfig(config));
            configSynced = true;
        } catch (RuntimeException ex) {
            configError = errorMessage(ex, key);
        }
        try {
            eciManagerClient.putRuntimeCredential("OSS", key.getAccessKeyId(), key.getSecret());
            credentialSynced = true;
        } catch (RuntimeException ex) {
            credentialError = errorMessage(ex, key);
        }
        boolean ok = configSynced && credentialSynced;
        String message;
        if (ok) {
            message = "8081 已同步";
        } else {
            message = "8081 同步不完整"
                    + (configError == null ? "" : "；Bucket/Region: " + configError)
                    + (credentialError == null ? "" : "；Key: " + credentialError);
        }
        return new OssSyncStatus(ok, configSynced, credentialSynced, message);
    }

    /** 组装 8081 OSS 配置；旧兼容快照没有专用 endpoint 字段时只同步 Bucket/Region。 */
    private static Map<String, String> syncConfig(OssRuntimeConfig config) {
        Map<String, String> values = new LinkedHashMap<>();
        if (config.eciEndpoint() != null || config.autodlEndpoint() != null) {
            values.put("ECI_OSS_PUBLIC_ENDPOINT", nullToEmpty(config.endpoint()));
            values.put("ECI_OSS_ENDPOINT", nullToEmpty(config.eciEndpoint()));
            values.put("ECI_OSS_AUTODL_ENDPOINT", nullToEmpty(config.autodlEndpoint()));
        }
        values.put("ECI_OSS_BUCKET", nullToEmpty(config.bucket()));
        values.put("ECI_OSS_REGION", nullToEmpty(config.region()));
        return values;
    }

    /** 配置同步允许空字符串，保持明确的回退公网语义。 */
    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /** 读取当前 OSS 凭据 ID 并写入 SystemConfig。 */
    private void persistCurrentId(UUID id) {
        SystemConfig config = systemConfigRepository.findById(OSS_CURRENT_CONFIG_KEY)
                .orElseGet(SystemConfig::new);
        config.setConfigKey(OSS_CURRENT_CONFIG_KEY);
        config.setConfigValue(id.toString());
        config.setUpdatedAt(Instant.now());
        systemConfigRepository.save(config);
    }

    /** 确认凭据存在、属于 OSS 且 Key/Secret 完整。 */
    private CloudAccessKey requireCompleteOssKey(UUID id) {
        CloudAccessKey key = requireOssKey(id);
        if (!hasCompletePair(key)) {
            throw new BusinessException("该 OSS Access Credential 不完整", HttpStatus.BAD_REQUEST);
        }
        return key;
    }

    /** 判断凭据是否包含完整 Key/Secret。 */
    private boolean hasCompletePair(CloudAccessKey key) {
        return key.getAccessKeyId() != null && !key.getAccessKeyId().isBlank()
                && key.getSecret() != null && !key.getSecret().isBlank();
    }

    /** 返回脱敏后的同步错误文本。 */
    private static String errorMessage(RuntimeException ex, CloudAccessKey key) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return "同步失败";
        }
        if (key.getAccessKeyId() != null && !key.getAccessKeyId().isBlank()) {
            message = message.replace(
                    key.getAccessKeyId(),
                    CloudAccessKeyService.maskAccessKey(key.getAccessKeyId())
            );
        }
        if (key.getSecret() != null && !key.getSecret().isBlank()) {
            message = message.replace(key.getSecret(), "***");
        }
        return message;
    }

    /** 将实体映射为不包含 Secret 和完整 AccessKey 的列表项。 */
    private OssAccessCredentialResponse toResponse(CloudAccessKey key, UUID currentId) {
        return new OssAccessCredentialResponse(
                key.getId(),
                key.getName(),
                CloudAccessKeyService.maskAccessKey(key.getAccessKeyId()),
                key.getId() != null && key.getId().equals(currentId),
                key.getUpdatedAt()
        );
    }

    /** 读取凭据并确认它属于 OSS 边界。 */
    private CloudAccessKey requireOssKey(UUID id) {
        CloudAccessKey key = repository.findById(id)
                .orElseThrow(() -> new BusinessException("OSS Access Credential 不存在", HttpStatus.NOT_FOUND));
        if (!isOssOnly(key)) {
            throw new BusinessException("该凭据不是独立 OSS Access Credential", HttpStatus.CONFLICT);
        }
        return key;
    }

    /** 判断凭据是否只绑定 OSS，避免 OSS 页面误改或误删共享凭据。 */
    private static boolean isOssOnly(CloudAccessKey key) {
        return key.getResources().size() == 1 && key.getResources().contains(CloudResource.OSS);
    }

    /** 校验并去除必填文本首尾空白。 */
    private static String requireText(String value, String emptyMessage, int maxLength, String tooLongMessage) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessException(emptyMessage, HttpStatus.BAD_REQUEST);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BusinessException(tooLongMessage, HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    /** 校验凭据值非空、未脱敏且长度合法。 */
    private static String requireCredential(String value, String emptyMessage, int maxLength, String tooLongMessage) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessException(emptyMessage, HttpStatus.BAD_REQUEST);
        }
        if (value.contains("****")) {
            throw new BusinessException("请提供完整的凭据值，不要提交脱敏值", HttpStatus.BAD_REQUEST);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BusinessException(tooLongMessage, HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    /** 读取当前 OSS 凭据 ID；非法或缺失值按未选择处理。 */
    private UUID readCurrentId() {
        return systemConfigRepository.findById(OSS_CURRENT_CONFIG_KEY)
                .map(SystemConfig::getConfigValue)
                .map(String::trim)
                .filter(value -> !value.isBlank())
                .map(value -> {
                    try {
                        return UUID.fromString(value);
                    } catch (IllegalArgumentException ex) {
                        return null;
                    }
                })
                .orElse(null);
    }
}
