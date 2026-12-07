package com.xjicloud.admin;

import com.xjicloud.admin.dto.AutoDlConnectionDtos.AutoDlTokenListResponse;
import com.xjicloud.admin.dto.AutoDlConnectionDtos.AutoDlTokenResponse;
import com.xjicloud.admin.dto.AutoDlConnectionDtos.AutoDlTokenTestResponse;
import com.xjicloud.admin.dto.AutoDlConnectionDtos.CreateAutoDlTokenRequest;
import com.xjicloud.admin.dto.AutoDlConnectionDtos.RenameAutoDlTokenRequest;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.EciManagerProperties;
import com.xjicloud.config.SystemConfig;
import com.xjicloud.config.SystemConfigRepository;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** AutoDL 独立 Token 目录；选用后推送到 8081，不写入 TrainingJob。 */
@Service
public class AutoDlTokenService {

    static final String CURRENT_CONFIG_KEY = "autodl.current-token-id";

    private final AutoDlTokenRepository repository;
    private final SystemConfigRepository systemConfigRepository;
    private final EciManagerClient eciManagerClient;
    private final EciManagerProperties eciManagerProperties;
    private volatile LatestTokenTestSnapshot latestTokenTest;

    /** 注入 Token 数据、当前选择和 eci-manager 客户端。 */
    public AutoDlTokenService(
            AutoDlTokenRepository repository,
            SystemConfigRepository systemConfigRepository,
            EciManagerClient eciManagerClient,
            EciManagerProperties eciManagerProperties
    ) {
        this.repository = repository;
        this.systemConfigRepository = systemConfigRepository;
        this.eciManagerClient = eciManagerClient;
        this.eciManagerProperties = eciManagerProperties;
    }

    /** 返回脱敏 Token 列表并标记当前选用项。 */
    public AutoDlTokenListResponse list() {
        UUID currentId = readCurrentId();
        List<AutoDlTokenResponse> items = repository.findAllByOrderByCreatedAtDesc().stream()
                .map(token -> toResponse(token, currentId))
                .toList();
        return new AutoDlTokenListResponse(currentId, items);
    }

    /** 新增 Token 但不自动切换当前项。 */
    @Transactional
    public AutoDlTokenResponse create(CreateAutoDlTokenRequest request) {
        if (request == null) {
            throw new BusinessException("请求体不能为空", HttpStatus.BAD_REQUEST);
        }
        String name = requireText(request.name(), "名称不能为空", "名称长度不能超过 128", 128);
        String tokenValue = requireToken(request.token());
        if (repository.existsByName(name)) {
            throw new BusinessException("AutoDL Token 名称已存在", HttpStatus.CONFLICT);
        }
        AutoDlToken token = new AutoDlToken();
        token.setName(name);
        token.setToken(tokenValue);
        Instant now = Instant.now();
        token.setCreatedAt(now);
        token.setUpdatedAt(now);
        return toResponse(repository.save(token), readCurrentId());
    }

    /** 仅修改 Token 名称，Token 值保持原值。 */
    @Transactional
    public AutoDlTokenResponse rename(UUID id, RenameAutoDlTokenRequest request) {
        AutoDlToken token = requireToken(id);
        if (request == null) {
            throw new BusinessException("请求体不能为空", HttpStatus.BAD_REQUEST);
        }
        String name = requireText(request.name(), "名称不能为空", "名称长度不能超过 128", 128);
        if (repository.existsByNameAndIdNot(name, id)) {
            throw new BusinessException("AutoDL Token 名称已存在", HttpStatus.CONFLICT);
        }
        token.setName(name);
        token.setUpdatedAt(Instant.now());
        return toResponse(repository.save(token), readCurrentId());
    }

    /** 选用 Token：先热更新 8081，再记录当前项。 */
    public synchronized AutoDlTokenResponse select(UUID id) {
        AutoDlToken token = requireToken(id);
        requireEciManagerConfigured("无法选用");
        eciManagerClient.putAutodlToken(token.getToken());
        try {
            persistCurrentId(id);
        } catch (RuntimeException ex) {
            throw new BusinessException(
                    "AutoDL Token 已推送到 eci-manager，但保存当前选用失败，请重试选用",
                    HttpStatus.INTERNAL_SERVER_ERROR
            );
        }
        return toResponse(token, id);
    }

    /** 使用已保存 Token 测通连接，详情再次脱敏并保存在当前进程内。 */
    public AutoDlTokenTestResponse test(UUID id) {
        AutoDlToken token = requireToken(id);
        requireEciManagerConfigured("无法测通");
        EciManagerClient.TestResult result = eciManagerClient.testAutodlToken(token.getToken());
        String detail = sanitize(result.detail(), token.getToken());
        latestTokenTest = new LatestTokenTestSnapshot(result.ok(), detail, Instant.now());
        return new AutoDlTokenTestResponse(result.ok(), maskToken(token.getToken()), detail);
    }

    /** 返回当前 Token 的配置状态和脱敏提示。 */
    public CurrentTokenSnapshot currentToken() {
        UUID currentId = readCurrentId();
        if (currentId == null) {
            return new CurrentTokenSnapshot(false, "");
        }
        return repository.findById(currentId)
                .map(token -> new CurrentTokenSnapshot(true, maskToken(token.getToken())))
                .orElseGet(() -> new CurrentTokenSnapshot(false, ""));
    }

    /** 返回当前进程最近一次已保存 Token 的测通结果。 */
    public LatestTokenTestSnapshot latestTokenTest() {
        return latestTokenTest;
    }

    /** 删除非当前 Token；当前项必须保持可用。 */
    @Transactional
    public void delete(UUID id) {
        AutoDlToken token = requireToken(id);
        if (id.equals(readCurrentId())) {
            throw new BusinessException("不能删除当前选用的 AutoDL Token", HttpStatus.CONFLICT);
        }
        repository.delete(token);
    }

    /** 将实体映射为不含完整 Token 的响应。 */
    private static AutoDlTokenResponse toResponse(AutoDlToken token, UUID currentId) {
        return new AutoDlTokenResponse(
                token.getId(),
                token.getName(),
                maskToken(token.getToken()),
                token.getId() != null && token.getId().equals(currentId),
                token.getUpdatedAt()
        );
    }

    /** 读取 Token 并确认存在。 */
    private AutoDlToken requireToken(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new BusinessException("AutoDL Token 不存在", HttpStatus.NOT_FOUND));
    }

    /** 写入当前 Token ID。 */
    private void persistCurrentId(UUID id) {
        SystemConfig config = systemConfigRepository.findById(CURRENT_CONFIG_KEY)
                .orElseGet(SystemConfig::new);
        config.setConfigKey(CURRENT_CONFIG_KEY);
        config.setConfigValue(id.toString());
        config.setUpdatedAt(Instant.now());
        systemConfigRepository.save(config);
    }

    /** 读取当前 Token ID；非法或缺失值按未选择处理。 */
    private UUID readCurrentId() {
        return systemConfigRepository.findById(CURRENT_CONFIG_KEY)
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

    /** 确认 eci-manager 已配置，失败时给出明确提示。 */
    private void requireEciManagerConfigured(String action) {
        if (!isEciManagerConfigured()) {
            throw new BusinessException(
                    "未配置 eci-manager 的 base-url 或 api-key，" + action,
                    HttpStatus.SERVICE_UNAVAILABLE
            );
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

    /** 脱敏上游测通详情中可能回显的完整 Token。 */
    private static String sanitize(String detail, String token) {
        String sanitized = detail == null ? "" : detail;
        return token == null || token.isBlank() ? sanitized : sanitized.replace(token, "***");
    }

    /** Token 只保留首尾两位，避免列表暴露完整值。 */
    private static String maskToken(String token) {
        return CloudAccessKeyService.maskAccessKey(token);
    }

    /** 校验并去除必填文本首尾空白。 */
    private static String requireText(String value, String emptyMessage, String tooLongMessage, int maxLength) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessException(emptyMessage, HttpStatus.BAD_REQUEST);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BusinessException(tooLongMessage, HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    /** 当前 Token 的脱敏状态。 */
    public record CurrentTokenSnapshot(boolean configured, String tokenHint) {
    }

    /** 进程内最近一次已保存 Token 测通结果。 */
    public record LatestTokenTestSnapshot(boolean ok, String detail, Instant testedAt) {
    }

    /** 校验 Token 非空、未脱敏且长度合法。 */
    private static String requireToken(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessException("Token 不能为空", HttpStatus.BAD_REQUEST);
        }
        if (value.contains("****")) {
            throw new BusinessException("请提供完整的 Token，不要提交脱敏值", HttpStatus.BAD_REQUEST);
        }
        String trimmed = value.trim();
        if (trimmed.length() > 512) {
            throw new BusinessException("Token 长度不能超过 512", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }
}
