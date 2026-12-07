package com.xjicloud.admin;

import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlDiagnosticsResponse;
import com.xjicloud.admin.dto.AutoDlDiagnosticsDtos.AutoDlTaskDefaultsResponse;
import com.xjicloud.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AutoDL Task Defaults 与高级诊断管理接口。 */
@RestController
@RequestMapping("/api/v1/admin/autodl")
public class AutoDlDiagnosticsController {

    private final AutoDlTaskDefaultsService taskDefaultsService;
    private final AutoDlDiagnosticsService diagnosticsService;

    /** 注入 Task Defaults 和诊断聚合服务。 */
    public AutoDlDiagnosticsController(
            AutoDlTaskDefaultsService taskDefaultsService,
            AutoDlDiagnosticsService diagnosticsService
    ) {
        this.taskDefaultsService = taskDefaultsService;
        this.diagnosticsService = diagnosticsService;
    }

    /** 返回 AutoDL 主页的只读 Task Defaults。 */
    @GetMapping(value = "/task-defaults", produces = "application/json;charset=UTF-8")
    public ApiResponse<AutoDlTaskDefaultsResponse> taskDefaults() {
        return ApiResponse.ok(taskDefaultsService.getTaskDefaults());
    }

    /** 返回连接、Token 和 Task Defaults 的组合诊断。 */
    @GetMapping(value = "/diagnostics", produces = "application/json;charset=UTF-8")
    public ApiResponse<AutoDlDiagnosticsResponse> diagnostics() {
        return ApiResponse.ok(diagnosticsService.getDiagnostics());
    }
}
