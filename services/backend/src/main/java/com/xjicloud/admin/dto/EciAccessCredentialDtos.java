package com.xjicloud.admin.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 阿里云 ECI 独立 Access Credential 管理接口的数据契约。 */
public final class EciAccessCredentialDtos {

    /** 工具类不允许实例化。 */
    private EciAccessCredentialDtos() {
    }

    /** ECI 凭据列表及当前选用项。 */
    public record EciAccessCredentialListResponse(
            UUID currentId,
            List<EciAccessCredentialResponse> items
    ) {
    }

    /** 新增 ECI 凭据；Secret 只允许在创建时提交。 */
    public record CreateEciAccessCredentialRequest(
            String name,
            String accessKeyId,
            String accessKeySecret
    ) {
    }

    /** 重命名 ECI 凭据；不支持原地修改 Key 或 Secret。 */
    public record RenameEciAccessCredentialRequest(String name) {
    }

    /** 选用 ECI 凭据后的本地状态。 */
    public record EciAccessCredentialSelectResponse(
            UUID id,
            String name,
            String accessKeyHint,
            boolean current,
            Instant updatedAt
    ) {
    }

    /** 已保存 ECI 凭据的测通结果。 */
    public record EciAccessCredentialTestResponse(
            boolean ok,
            String accessKeyHint,
            String detail
    ) {
    }

    /** 列表只暴露名称、脱敏 Key、当前状态和更新时间。 */
    public record EciAccessCredentialResponse(
            UUID id,
            String name,
            String accessKeyHint,
            boolean current,
            Instant updatedAt
    ) {
    }
}
