package com.xjicloud.admin;

import com.xjicloud.admin.dto.OssAccessCredentialDtos.CreateOssAccessCredentialRequest;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialListResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialSelectResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.OssAccessCredentialTestResponse;
import com.xjicloud.admin.dto.OssAccessCredentialDtos.RenameOssAccessCredentialRequest;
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

/** OSS 独立 Access Credential 管理接口。 */
@RestController
@RequestMapping("/api/v1/admin/oss/access-keys")
public class OssAccessCredentialController {

    private final OssAccessCredentialService service;

    public OssAccessCredentialController(OssAccessCredentialService service) {
        this.service = service;
    }

    /** 返回 OSS 凭据列表和当前选用项。 */
    @GetMapping
    public ApiResponse<OssAccessCredentialListResponse> list() {
        return ApiResponse.ok(service.list());
    }

    /** 新增 OSS 凭据但不自动选用。 */
    @PostMapping
    public ApiResponse<OssAccessCredentialResponse> create(
            @RequestBody CreateOssAccessCredentialRequest request
    ) {
        return ApiResponse.ok(service.create(request));
    }

    /** 选用 OSS 凭据并返回 8081 同步结果。 */
    @PostMapping("/{id}/select")
    public ApiResponse<OssAccessCredentialSelectResponse> select(@PathVariable("id") String id) {
        return ApiResponse.ok(service.select(parseId(id)));
    }

    /** 使用已保存凭据测试 8080 公网 OSS 路径。 */
    @PostMapping("/{id}/test")
    public ApiResponse<OssAccessCredentialTestResponse> test(@PathVariable("id") String id) {
        return ApiResponse.ok(service.test(parseId(id)));
    }

    /** 仅修改 OSS 凭据名称。 */
    @PutMapping("/{id}")
    public ApiResponse<OssAccessCredentialResponse> rename(
            @PathVariable("id") String id,
            @RequestBody RenameOssAccessCredentialRequest request
    ) {
        return ApiResponse.ok(service.rename(parseId(id), request));
    }

    /** 删除非当前 OSS 凭据。 */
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
