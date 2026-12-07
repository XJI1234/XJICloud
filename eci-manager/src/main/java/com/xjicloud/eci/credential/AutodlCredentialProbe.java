package com.xjicloud.eci.credential;

/**
 * 用指定 Token 调 AutoDL 私有云只读接口测通。失败抛异常，由 {@link AutodlCredentialTester} 转成 ok=false。
 * <p>
 * 实现不缓存 Token：每次调用使用传入的当前 Token，替换后即时生效。
 */
public interface AutodlCredentialProbe {

    /** 只读探测（列部署），不创建任何计费资源。 */
    void probeToken(String token);
}
