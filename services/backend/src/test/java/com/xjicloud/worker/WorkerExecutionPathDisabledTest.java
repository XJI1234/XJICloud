package com.xjicloud.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.xjicloud.auth.JwtService;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.WorkerProperties;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkerExecutionPathDisabledTest {

    // Verifies that all legacy training callbacks reject requests with HTTP 410.
    @Test
    void legacyProgressCompletionAndFailureCallbacksReturnGone() {
        WorkerService workerService = new WorkerService(
                mock(WorkerNodeRepository.class),
                mock(JwtService.class),
                new WorkerProperties("test-secret", 60, 0)
        );

        assertThatThrownBy(() -> workerService.reportProgress(null, UUID.randomUUID(), null))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getStatus().value()).isEqualTo(410);
                });
        assertThatThrownBy(() -> workerService.completeJob(null, UUID.randomUUID(), null))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getStatus().value()).isEqualTo(410);
                });
        assertThatThrownBy(() -> workerService.failJob(null, UUID.randomUUID(), null))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getStatus().value()).isEqualTo(410);
                });
    }
}
