package com.xjicloud.eci.credential;

/**
 * 8081 当前凭据作用的资源。未知值由 HTTP 层返回 400。
 * <p>
 * {@link #ECI_OPENAPI} 与 {@link #OSS} 使用成对 AK/SK；
 * {@link #AUTODL} 使用单个 Token（AutoDL 私有云弹性部署 API）。
 */
public enum AliyunResource {
    ECI_OPENAPI,
    OSS,
    AUTODL
}
