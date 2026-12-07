package com.xjicloud.eci.credential;

import com.xjicloud.eci.common.BusinessException;
import com.xjicloud.eci.config.AutodlProperties;
import com.xjicloud.eci.credential.dto.RuntimeCredentialTestResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AutoDL 测通规则：草稿优先且不落盘；服务地址未配置或缺 Token 返回 400。不 mock SUT。
 */
class AutodlCredentialTesterTest {

    private RecordingAutodlCredentialProbe probe;
    private AutodlProperties properties;
    private AutodlCredentialTester tester;

    @BeforeEach
    void setUp() {
        probe = new RecordingAutodlCredentialProbe();
        properties = new AutodlProperties();
        properties.setBaseUrl("https://autodl.example.test");
        tester = new AutodlCredentialTester(properties, probe);
    }

    @Test
    void draftTokenWinsOverSaved() {
        RuntimeCredentialTestResult result = tester.test("autodl-token-draft-01", "autodl-token-saved-01");

        assertThat(result.getResource()).isEqualTo("AUTODL");
        assertThat(result.isOk()).isTrue();
        assertThat(result.getAccessKeyHint()).isEqualTo(CredentialHint.mask("autodl-token-draft-01"));
        assertThat(result.getDetail()).isEmpty();
        assertThat(probe.calls()).isEqualTo(1);
        assertThat(probe.lastToken()).isEqualTo("autodl-token-draft-01");
    }

    @Test
    void omittedDraftProbesSavedToken() {
        RuntimeCredentialTestResult result = tester.test("  ", "autodl-token-saved-01");

        assertThat(result.isOk()).isTrue();
        assertThat(result.getAccessKeyHint()).isEqualTo(CredentialHint.mask("autodl-token-saved-01"));
        assertThat(probe.lastToken()).isEqualTo("autodl-token-saved-01");
    }

    @Test
    void blankDraftAndSavedRejectsWithoutProbe() {
        assertThatThrownBy(() -> tester.test(null, ""))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Token")
                .extracting(ex -> ((BusinessException) ex).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(probe.calls()).isZero();
    }

    @Test
    void missingBaseUrlRejectsWithClearReason() {
        properties.setBaseUrl("  ");

        assertThatThrownBy(() -> tester.test("autodl-token-draft-01", ""))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("服务地址未配置")
                .extracting(ex -> ((BusinessException) ex).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(probe.calls()).isZero();
    }

    @Test
    void probeFailureReturnsOkFalseAndMasksToken() {
        probe.failWith(new IllegalStateException(
                "AutoDL Token 无效或权限不足（HTTP 401） token=autodl-token-draft-01"));

        RuntimeCredentialTestResult result = tester.test("autodl-token-draft-01", "");

        assertThat(result.isOk()).isFalse();
        assertThat(result.getDetail()).contains("401");
        assertThat(result.getDetail()).doesNotContain("autodl-token-draft-01");
        assertThat(result.getAccessKeyHint()).doesNotContain("autodl-token-draft-01");
        assertThat(probe.calls()).isEqualTo(1);
    }
}
