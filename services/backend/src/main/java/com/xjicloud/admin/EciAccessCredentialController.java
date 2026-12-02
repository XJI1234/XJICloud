package com.xjicloud.admin;

import com.xjicloud.admin.dto.EciAccessCredentialDtos.CreateEciAccessCredentialRequest;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialListResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialSelectResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.EciAccessCredentialTestResponse;
import com.xjicloud.admin.dto.EciAccessCredentialDtos.RenameEciAccessCredentialRequest;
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

/** 阿里云 ECI 独立 Access Credential 管理接口。 */
@RestController
@RequestMapping("/api/v1/admin/eci/access-keys")
public class EciAccessCredentialController {

    private final EciAccessCredentialService service;

    /** 注入 ECI 独立凭据服务。 */
    public EciAccessCredentialController(EciAccessCredentialService service) {
        this.service = service;
    }

    /** 返回 ECI 凭据列表和当前选用项。 */
    @GetMapping
    public ApiResponse<EciAccessCredentialListResponse> list() {
        return ApiResponse.ok(service.list());
    }

    /** 新增 ECI 凭据但不自动选用。 */
    @PostMapping
    public ApiResponse<EciAccessCredentialResponse> create(
            @RequestBody CreateEciAccessCredentialRequest request
    ) {
        return ApiResponse.ok(service.create(request));
    }

    /** 选用 ECI 凭据并热更新 8081。 */
    @PostMapping("/{id}/select")
    public ApiResponse<EciAccessCredentialSelectResponse> select(@PathVariable("id") String id) {
        return ApiResponse.ok(service.select(parseId(id)));
    }

    /** 使用已保存 ECI 凭据测通连接。 */
    @PostMapping("/{id}/test")
    public ApiResponse<EciAccessCredentialTestResponse> test(@PathVariable("id") String id) {
        return ApiResponse.ok(service.test(parseId(id)));
    }

    /** 仅修改 ECI 凭据名称。 */
    @PutMapping("/{id}")
    public ApiResponse<EciAccessCredentialResponse> rename(
            @PathVariable("id") String id,
            @RequestBody RenameEciAccessCredentialRequest request
    ) {
        return ApiResponse.ok(service.rename(parseId(id), request));
    }

    /** 删除非当前 ECI 凭据。 */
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
