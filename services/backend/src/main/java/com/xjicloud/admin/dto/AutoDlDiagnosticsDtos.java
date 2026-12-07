package com.xjicloud.admin.dto;

import java.time.Instant;
import java.util.List;

/** AutoDL Task Defaults 与高级诊断接口的数据契约。 */
public final class AutoDlDiagnosticsDtos {

    private AutoDlDiagnosticsDtos() {
    }

    /** 只读 Task Defaults 的 8 个展示字段。 */
    public record AutoDlTaskDefaultsResponse(List<AutoDlTaskDefaultField> fields) {
    }

    /** 单个展示字段的有效值、状态、来源和原因。 */
    public record AutoDlTaskDefaultField(
            String key,
            String label,
            Object value,
            Object displayValue,
            String status,
            String source,
            String reason
    ) {
    }

    /** 诊断中的单个 Task Defaults 属性键。 */
    public record AutoDlTaskDefaultProperty(
            String key,
            Object value,
            String status,
            String source,
            String reason
    ) {
    }

    /** 聚合后的 AutoDL 高级诊断。 */
    public record AutoDlDiagnosticsResponse(
            boolean eciManagerReachable,
            AutoDlAddressDiagnostic autodl,
            CurrentTokenDiagnostic currentToken,
            List<AutoDlTaskDefaultProperty> taskDefaultsProperties,
            LastTokenTestDiagnostic lastTokenTest
    ) {
    }

    /** 当前 AutoDL 地址及其来源。 */
    public record AutoDlAddressDiagnostic(String baseUrl, String source) {
    }

    /** 当前 Token 的脱敏状态。 */
    public record CurrentTokenDiagnostic(boolean configured, String tokenHint) {
    }

    /** 最近一次已保存 Token 的测通结果。 */
    public record LastTokenTestDiagnostic(Boolean ok, String detail, Instant testedAt) {
    }
}
