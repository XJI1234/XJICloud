package com.xjicloud.admin.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** AutoDL 连接与独立 Token 管理接口的数据契约。 */
public final class AutoDlConnectionDtos {

    private AutoDlConnectionDtos() {
    }

    /** AutoDL 私有云 API 地址。 */
    public record AutoDlConnectionRequest(String baseUrl) {
    }

    /** AutoDL 私有云 API 地址响应。 */
    public record AutoDlConnectionResponse(String baseUrl) {
    }

    /** Token 列表及当前选用项。 */
    public record AutoDlTokenListResponse(UUID currentId, List<AutoDlTokenResponse> items) {
    }

    /** 新增 Token；完整值只允许在创建时提交。 */
    public record CreateAutoDlTokenRequest(String name, String token) {
    }

    /** 仅修改 Token 名称。 */
    public record RenameAutoDlTokenRequest(String name) {
    }

    /** 已保存 Token 的测通结果，不返回完整 Token。 */
    public record AutoDlTokenTestResponse(boolean ok, String tokenHint, String detail) {
    }

    /** 列表只暴露名称、脱敏 Token、当前状态和更新时间。 */
    public record AutoDlTokenResponse(
            UUID id,
            String name,
            String tokenHint,
            boolean current,
            Instant updatedAt
    ) {
    }
}
