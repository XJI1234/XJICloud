package com.xjicloud.admin;

import com.xjicloud.admin.dto.AutoDlConnectionDtos.AutoDlTokenListResponse;
import com.xjicloud.admin.dto.AutoDlConnectionDtos.AutoDlTokenResponse;
import com.xjicloud.admin.dto.AutoDlConnectionDtos.AutoDlTokenTestResponse;
import com.xjicloud.admin.dto.AutoDlConnectionDtos.CreateAutoDlTokenRequest;
import com.xjicloud.admin.dto.AutoDlConnectionDtos.RenameAutoDlTokenRequest;
import com.xjicloud.common.ApiResponse;
import com.xjicloud.common.BusinessException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AutoDL 独立 Token 管理接口。 */
@RestController
@RequestMapping("/api/v1/admin/autodl/tokens")
public class AutoDlTokenController {

    private final AutoDlTokenService service;

    public AutoDlTokenController(AutoDlTokenService service) {
        this.service = service;
    }

    /** 返回脱敏 Token 列表和当前选用项。 */
    @GetMapping
    public ApiResponse<AutoDlTokenListResponse> list() {
        return ApiResponse.ok(service.list());
    }

    /** 新增 Token 但不自动选用。 */
    @PostMapping
    public ApiResponse<AutoDlTokenResponse> create(@RequestBody CreateAutoDlTokenRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    /** 选用 Token 并热更新 8081。 */
    @PostMapping("/{id}/select")
    public ApiResponse<AutoDlTokenResponse> select(@PathVariable("id") String id) {
        return ApiResponse.ok(service.select(parseId(id)));
    }

    /** 使用已保存 Token 测通 AutoDL。 */
    @PostMapping("/{id}/test")
    public ApiResponse<AutoDlTokenTestResponse> test(@PathVariable("id") String id) {
        return ApiResponse.ok(service.test(parseId(id)));
    }

    /** 仅修改 Token 名称。 */
    @PutMapping("/{id}")
    public ApiResponse<AutoDlTokenResponse> rename(
            @PathVariable("id") String id,
            @RequestBody RenameAutoDlTokenRequest request
    ) {
        return ApiResponse.ok(service.rename(parseId(id), request));
    }

    /** 删除非当前 Token。 */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable("id") String id) {
        service.delete(parseId(id));
        return ApiResponse.ok(null);
    }

    /** 将路径 ID 转成 UUID，非法格式返回 400。 */
    private static UUID parseId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("id 格式无效", HttpStatus.BAD_REQUEST);
        }
    }
}
