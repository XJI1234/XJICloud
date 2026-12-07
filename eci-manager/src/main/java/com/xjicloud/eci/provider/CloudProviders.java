package com.xjicloud.eci.provider;

import org.springframework.stereotype.Component;

/**
 * 按 provider 名取云实现：ECI 走既有 {@link EciProvider}，AUTODL 走 {@link AutodlDeploymentProvider}。
 * <p>
 * 旧任务/实例的 provider 为空时按 ECI，保持既有数据语义。
 */
@Component
public class CloudProviders {

    public static final String ECI = "ECI";
    public static final String AUTODL = "AUTODL";

    private final EciProvider eciProvider;
    private final AutodlDeploymentProvider autodlDeploymentProvider;

    public CloudProviders(EciProvider eciProvider, AutodlDeploymentProvider autodlDeploymentProvider) {
        this.eciProvider = eciProvider;
        this.autodlDeploymentProvider = autodlDeploymentProvider;
    }

    /** provider 为空或未知时按 ECI（兼容旧行与省略 provider 的旧调用方）。 */
    public EciProvider forName(String provider) {
        return AUTODL.equalsIgnoreCase(provider) ? autodlDeploymentProvider : eciProvider;
    }

    /** 规范化请求里的 provider；仅接受 ECI / AUTODL（大小写不敏感），省略时 ECI。 */
    public static String normalize(String provider) {
        if (provider == null || provider.isBlank()) {
            return ECI;
        }
        String value = provider.trim().toUpperCase(java.util.Locale.ROOT);
        if (ECI.equals(value) || AUTODL.equals(value)) {
            return value;
        }
        throw new IllegalArgumentException("provider 须为 ECI 或 AUTODL");
    }
}
