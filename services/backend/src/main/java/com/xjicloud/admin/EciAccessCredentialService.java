package com.xjicloud.admin;

import com.xjicloud.admin.dto.EciAccessCredentialDtos.CreateEciAccessCredentialRequest;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialListResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialSelectResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialTestResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.RenameEciAccessCredentialRequest;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.EciManagerProperties;
import com.xjicloud.config.SystemConfig;
import com.xjicloud.config.SystemConfigRepository;
import java.net.URI;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 阿里云 ECI 独立 Access Credential 边界；旧通用云密钥接口保持兼容。 */
@Service
public class EciAccessCredentialService {

    public static final String ECI_CURRENT_CONFIG_KEY =
            CloudAccessKeyService.currentConfigKey(CloudResource.ECI_OPENAPI);

    private final CloudAccessKeyRepository repository;
    private final SystemConfigRepository systemConfigRepository;
    private final EciManagerClient eciManagerClient;
    private final EciManagerProperties eciManagerProperties;

    /** 注入 ECI 凭据数据、当前选择和 eci-manager 客户端。 */
    public EciAccessCredentialService(
            CloudAccessKeyRepository repository,
            SystemConfigRepository systemConfigRepository,
            EciManagerClient eciManagerClient,
            EciManagerProperties eciManagerProperties
    ) {
        this.repository = repository;
        this.systemConfigRepository = systemConfigRepository;
        this.eciManagerClient = eciManagerClient;
        this.eciManagerProperties = eciManagerProperties;
    }

    /** 返回仅绑定 ECI 的凭据，并标记当前选用项。 */
    public EciAccessCredentialListResponse list() {
        UUID currentId = readCurrentId();
        List<EciAccessCredentialResponse> items = repository
                .findAllByResourceOrderByCreatedAtDesc(CloudResource.ECI_OPENAPI)
                .stream()
                .filter(EciAccessCredentialService::isEciOnly)
                .map(key -> toResponse(key, currentId))
                .toList();
        return new EciAccessCredentialListResponse(currentId, items);
    }

    /** 新增 ECI 凭据但不自动切换当前项。 */
    @Transactional
    public EciAccessCredentialResponse create(CreateEciAccessCredentialRequest request) {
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
            throw new BusinessException("ECI Access Credential 名称已存在", HttpStatus.CONFLICT);
        }
        CloudAccessKey key = new CloudAccessKey();
        key.setName(name);
        key.setAccessKeyId(accessKeyId);
        key.setSecret(secret);
        key.setLabel("");
        key.setResources(EnumSet.of(CloudResource.ECI_OPENAPI));
        Instant now = Instant.now();
        key.setCreatedAt(now);
        key.setUpdatedAt(now);
        return toResponse(repository.save(key), readCurrentId());
    }

    /** 仅修改 ECI 凭据名称，Key 和 Secret 保持原值。 */
    @Transactional
    public EciAccessCredentialResponse rename(UUID id, RenameEciAccessCredentialRequest request) {
        CloudAccessKey key = requireEciKey(id);
        String name = requireText(request.name(), "名称不能为空", 128, "名称长度不能超过 128");
        if (repository.existsByNameAndIdNot(name, id)) {
            throw new BusinessException("ECI Access Credential 名称已存在", HttpStatus.CONFLICT);
        }
        key.setName(name);
        key.setUpdatedAt(Instant.now());
        return toResponse(repository.save(key), readCurrentId());
    }

    /** 删除非当前 ECI 凭据；当前凭据必须保持可用。 */
    @Transactional
    public void delete(UUID id) {
        CloudAccessKey key = requireEciKey(id);
        if (id.equals(readCurrentId())) {
            throw new BusinessException("不能删除当前选用的 ECI Access Credential", HttpStatus.CONFLICT);
        }
        repository.delete(key);
    }

    /** 选用 ECI 凭据：先热更新 8081，再记录当前项。 */
    public synchronized EciAccessCredentialSelectResponse select(UUID id) {
        CloudAccessKey key = requireCompleteEciKey(id);
        requireEciManagerForSelect();
        eciManagerClient.putRuntimeCredential("ECI_OPENAPI", key.getAccessKeyId(), key.getSecret());
        try {
            persistCurrentId(id);
        } catch (RuntimeException ex) {
            throw new BusinessException(
                    "ECI 凭据已推送到 eci-manager，但保存当前选用失败，请重试选用",
                    HttpStatus.INTERNAL_SERVER_ERROR
            );
        }
        return new EciAccessCredentialSelectResponse(
                key.getId(),
                key.getName(),
                CloudAccessKeyService.maskAccessKey(key.getAccessKeyId()),
                true,
                key.getUpdatedAt()
        );
    }

    /** 使用已保存凭据测通 ECI 连接。 */
    public EciAccessCredentialTestResponse test(UUID id) {
        CloudAccessKey key = requireCompleteEciKey(id);
        requireEciManagerForTest();
        EciManagerClient.TestResult result = eciManagerClient.testRuntimeCredential(
                "ECI_OPENAPI",
                key.getAccessKeyId(),
                key.getSecret()
        );
        return new EciAccessCredentialTestResponse(
                result.ok(),
                CloudAccessKeyService.maskAccessKey(key.getAccessKeyId()),
                sanitizeDetail(result.detail(), key)
        );
    }

    /** 读取当前 ECI 凭据 ID 并写入 SystemConfig。 */
    private void persistCurrentId(UUID id) {
        SystemConfig config = systemConfigRepository.findById(ECI_CURRENT_CONFIG_KEY)
                .orElseGet(SystemConfig::new);
        config.setConfigKey(ECI_CURRENT_CONFIG_KEY);
        config.setConfigValue(id.toString());
        config.setUpdatedAt(Instant.now());
        systemConfigRepository.save(config);
    }

    /** 确认凭据存在、属于 ECI 且 Key/Secret 完整。 */
    private CloudAccessKey requireCompleteEciKey(UUID id) {
        CloudAccessKey key = requireEciKey(id);
        if (!hasCompletePair(key)) {
            throw new BusinessException("该 ECI Access Credential 不完整", HttpStatus.BAD_REQUEST);
        }
        return key;
    }

    /** 判断凭据是否包含完整 Key/Secret。 */
    private boolean hasCompletePair(CloudAccessKey key) {
        return key.getAccessKeyId() != null && !key.getAccessKeyId().isBlank()
                && key.getSecret() != null && !key.getSecret().isBlank();
    }

    /** 确认 eci-manager 已配置，保持旧选用语义。 */
    private void requireEciManagerForSelect() {
        if (!isEciManagerConfigured()) {
            throw new BusinessException("未配置 eci-manager 的 base-url 或 api-key，无法选用", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    /** 确认 eci-manager 已配置，保持旧测通语义。 */
    private void requireEciManagerForTest() {
        if (!isEciManagerConfigured()) {
            throw new BusinessException("未配置 eci-manager 的 base-url 或 api-key，无法测通", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    /** 判断 eci-manager 地址和 API Key 是否可用。 */
    private boolean isEciManagerConfigured() {
        if (!eciManagerProperties.hasApiKey()) {
            return false;
        }
        try {
            URI uri = URI.create(eciManagerProperties.baseUrl().trim());
            return uri.getHost() != null && !uri.getHost().isBlank();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** 脱敏测通详情中的完整 Key 和 Secret。 */
    private static String sanitizeDetail(String detail, CloudAccessKey key) {
        String sanitized = detail == null ? "" : detail;
        if (key.getSecret() != null && !key.getSecret().isBlank()) {
            sanitized = sanitized.replace(key.getSecret(), "***");
        }
        if (key.getAccessKeyId() != null && !key.getAccessKeyId().isBlank()) {
            sanitized = sanitized.replace(
                    key.getAccessKeyId(),
                    CloudAccessKeyService.maskAccessKey(key.getAccessKeyId())
            );
        }
        return sanitized;
    }

    /** 将实体映射为不包含 Secret 和完整 AccessKey 的响应。 */
    private EciAccessCredentialResponse toResponse(CloudAccessKey key, UUID currentId) {
        return new EciAccessCredentialResponse(
                key.getId(),
                key.getName(),
                CloudAccessKeyService.maskAccessKey(key.getAccessKeyId()),
                key.getId() != null && key.getId().equals(currentId),
                key.getUpdatedAt()
        );
    }

    /** 读取凭据并确认它属于独立 ECI 边界。 */
    private CloudAccessKey requireEciKey(UUID id) {
        CloudAccessKey key = repository.findById(id)
                .orElseThrow(() -> new BusinessException("ECI Access Credential 不存在", HttpStatus.NOT_FOUND));
        if (!isEciOnly(key)) {
            throw new BusinessException("该凭据不是独立 ECI Access Credential", HttpStatus.CONFLICT);
        }
        return key;
    }

    /** 判断凭据只绑定 ECI，避免新边界误改共享或 OSS 记录。 */
    private static boolean isEciOnly(CloudAccessKey key) {
        return key.getResources().size() == 1 && key.getResources().contains(CloudResource.ECI_OPENAPI);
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

    /** 读取当前 ECI 凭据 ID；非法或缺失值按未选择处理。 */
    private UUID readCurrentId() {
        return systemConfigRepository.findById(ECI_CURRENT_CONFIG_KEY)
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
