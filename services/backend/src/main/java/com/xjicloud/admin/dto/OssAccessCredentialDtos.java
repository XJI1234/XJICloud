package com.xjicloud.admin.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** OSS 独立 Access Credential 管理接口的数据契约。 */
public final class OssAccessCredentialDtos {

    private OssAccessCredentialDtos() {
    }

    /** OSS 凭据列表及当前选用项。 */
    public record OssAccessCredentialListResponse(
            UUID currentId,
            List<OssAccessCredentialResponse> items
    ) {
    }

    /** 新增 OSS 凭据；Secret 只允许在创建时提交。 */
    public record CreateOssAccessCredentialRequest(
            String name,
            String accessKeyId,
            String accessKeySecret
    ) {
    }

    /** 重命名 OSS 凭据；不支持原地修改 Key 或 Secret。 */
    public record RenameOssAccessCredentialRequest(String name) {
    }

    /** 选用 OSS 凭据后的本地状态与 8081 同步结果。 */
    public record OssAccessCredentialSelectResponse(
            UUID id,
            String name,
            String accessKeyHint,
            boolean current,
            Instant updatedAt,
            OssSyncStatus sync
    ) {
    }

    /** 已保存 OSS 凭据的公网测通结果。 */
    public record OssAccessCredentialTestResponse(
            boolean ok,
            String accessKeyHint,
            String detail
    ) {
    }

    /** 列表只暴露名称、脱敏 Key、当前状态和更新时间。 */
    public record OssAccessCredentialResponse(
            UUID id,
            String name,
            String accessKeyHint,
            boolean current,
            Instant updatedAt
    ) {
    }
}
