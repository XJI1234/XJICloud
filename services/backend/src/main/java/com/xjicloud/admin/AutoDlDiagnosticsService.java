package com.xjicloud.admin;

import com.xjicloud.admin.AutoDlTokenService.CurrentTokenSnapshot;
import com.xjicloud.admin.AutoDlTokenService.LatestTokenTestSnapshot;
import com.xjicloud.admin.EciManagerClient.AutodlConnectionDetails;
import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlAddressDiagnostic;
import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlDiagnosticsResponse;
import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.CurrentTokenDiagnostic;
import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.LastTokenTestDiagnostic;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.EciManagerProperties;
import com.xjicloud.config.OssProperties;
import org.springframework.stereotype.Service;

/** 聚合不会泄漏凭据的 AutoDL 高级诊断。 */
@Service
public class AutoDlDiagnosticsService {

    private static final String MISSING = "missing";

    private final EciManagerClient eciManagerClient;
    private final AutoDlTaskDefaultsService taskDefaultsService;
    private final AutoDlTokenService autoDlTokenService;
    private final EciManagerProperties eciManagerProperties;
    private final OssProperties ossProperties;

    /** 注入诊断所需的只读数据来源。 */
    public AutoDlDiagnosticsService(
            EciManagerClient eciManagerClient,
            AutoDlTaskDefaultsService taskDefaultsService,
            AutoDlTokenService autoDlTokenService,
            EciManagerProperties eciManagerProperties,
            OssProperties ossProperties
    ) {
        this.eciManagerClient = eciManagerClient;
        this.taskDefaultsService = taskDefaultsService;
        this.autoDlTokenService = autoDlTokenService;
        this.eciManagerProperties = eciManagerProperties;
        this.ossProperties = ossProperties;
    }

    /** 返回 8081 可达性、连接、Token、默认值属性键及最近测通结果。 */
    public AutoDlDiagnosticsResponse getDiagnostics() {
        boolean reachable = eciManagerClient.isHealthy();
        AutodlConnectionDetails connection = readConnection();
        CurrentTokenSnapshot token = autoDlTokenService.currentToken();
        LatestTokenTestSnapshot latestTest = autoDlTokenService.latestTokenTest();
        return new AutoDlDiagnosticsResponse(
                reachable,
                new AutoDlAddressDiagnostic(connection.baseUrl(), connection.source()),
                new CurrentTokenDiagnostic(token.configured(), token.tokenHint()),
                taskDefaultsService.getProperties(),
                new LastTokenTestDiagnostic(
                        latestTest == null ? null : latestTest.ok(),
                        latestTest == null ? "" : sanitize(latestTest.detail()),
                        latestTest == null ? null : latestTest.testedAt()
                )
        );
    }

    /** 8081 读取失败时仍返回诊断，只把连接标记为缺失。 */
    private AutodlConnectionDetails readConnection() {
        try {
            return eciManagerClient.getAutodlConnectionDetails();
        } catch (BusinessException ex) {
            return new AutodlConnectionDetails("", MISSING);
        }
    }

    /** 脱敏诊断详情中可能出现的服务 API Key 或 OSS Secret。 */
    private String sanitize(String detail) {
        String sanitized = detail == null ? "" : detail;
        sanitized = replaceSecret(sanitized, eciManagerProperties.apiKey());
        sanitized = replaceSecret(sanitized, ossProperties.secretKey());
        return replaceSecret(sanitized, ossProperties.accessKey());
    }

    /** 将已配置的非空密钥替换为占位符。 */
    private static String replaceSecret(String value, String secret) {
        if (secret == null || secret.isBlank()) {
            return value;
        }
        return value.replace(secret, "***");
    }
}
