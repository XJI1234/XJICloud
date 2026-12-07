package com.xjicloud.admin.dto;

/** 8080 本地更新后向 8081 同步 OSS 配置与凭据的结果。 */
public record OssSyncStatus(
        boolean ok,
        boolean configSynced,
        boolean credentialSynced,
        String message
) {
}
