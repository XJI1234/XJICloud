package com.xjicloud.eci.credential;

import com.xjicloud.eci.common.BusinessException;
import com.xjicloud.eci.config.AutodlProperties;
import com.xjicloud.eci.credential.dto.RuntimeCredentialTestResult;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * AutoDL Token 测通：草稿优先，其次已保存；不写库、不缓存 Token。
 */
@Component
public class AutodlCredentialTester {

    private final AutodlProperties autodlProperties;
    private final AutodlCredentialProbe probe;

    public AutodlCredentialTester(AutodlProperties autodlProperties, AutodlCredentialProbe probe) {
        this.autodlProperties = autodlProperties;
        this.probe = probe;
    }

    public RuntimeCredentialTestResult test(String draftToken, String savedToken) {
        if (!autodlProperties.hasTarget()) {
            throw new BusinessException(
                    "AutoDL 服务地址未配置（eci.autodl.base-url / ECI_AUTODL_BASE_URL），不能测通");
        }
        String token = resolveToken(draftToken, savedToken);
        String hint = CredentialHint.mask(token);
        try {
            probe.probeToken(token);
            return new RuntimeCredentialTestResult(AliyunResource.AUTODL.name(), true, hint, "");
        } catch (RuntimeException ex) {
            String detail = ex.getMessage() == null ? "" : ex.getMessage();
            if (detail.contains(token)) {
                detail = detail.replace(token, "***");
            }
            return new RuntimeCredentialTestResult(AliyunResource.AUTODL.name(), false, hint, detail);
        }
    }

    private static String resolveToken(String draftToken, String savedToken) {
        if (StringUtils.hasText(draftToken)) {
            return draftToken.trim();
        }
        if (!StringUtils.hasText(savedToken)) {
            throw new BusinessException("当前 Token 未配置，不能测通");
        }
        return savedToken.trim();
    }
}
