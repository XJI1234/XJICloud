package com.xjicloud.eci.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/**
 * 绑定配置前缀 {@code eci.autodl.} 的 AutoDL 私有云属性。
 * <p>
 * API HOST 由使用者提供，不内置默认值；未配置时测通返回明确提示，不猜测地址。
 */
@ConfigurationProperties(prefix = "eci.autodl")
public class AutodlProperties {

    /** AutoDL 私有云弹性部署 API HOST（如 https://私有云域名），对应 {@code ECI_AUTODL_BASE_URL}。 */
    private String baseUrl = "";

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    /** 是否已配置 API 服务地址。 */
    public boolean hasTarget() {
        return StringUtils.hasText(baseUrl);
    }

    /** 将当前运行时快照中的 AutoDL 地址投影到兼容属性。 */
    public void applyCloudConfig(CloudResourceConfigSnapshot snapshot) {
        setBaseUrl(snapshot.autodl().baseUrl());
    }
}
