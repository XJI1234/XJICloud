package com.xjicloud.admin;

import com.xjicloud.admin.dto.AutoDlConnectionDtos.AutoDlConnectionRequest;
import com.xjicloud.admin.dto.AutoDlConnectionDtos.AutoDlConnectionResponse;
import com.xjicloud.common.ApiResponse;
import com.xjicloud.common.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AutoDL 私有云 API 地址管理接口。 */
@RestController
@RequestMapping("/api/v1/admin/autodl/connection")
public class AutoDlConnectionController {

    private final EciManagerClient eciManagerClient;

    public AutoDlConnectionController(EciManagerClient eciManagerClient) {
        this.eciManagerClient = eciManagerClient;
    }

    /** 读取 8081 当前生效的 AutoDL API 地址。 */
    @GetMapping
    public ApiResponse<AutoDlConnectionResponse> get() {
        return ApiResponse.ok(eciManagerClient.getAutodlConnection());
    }

    /** 保存地址并通过 8081 运行时配置立即生效。 */
    @PutMapping
    public ApiResponse<AutoDlConnectionResponse> save(@RequestBody AutoDlConnectionRequest request) {
        if (request == null) {
            throw new BusinessException("请求体不能为空", HttpStatus.BAD_REQUEST);
        }
        return ApiResponse.ok(eciManagerClient.saveAutodlConnection(request.baseUrl()));
    }
}
