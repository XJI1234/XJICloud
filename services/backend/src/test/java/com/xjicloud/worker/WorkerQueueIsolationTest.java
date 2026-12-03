package com.xjicloud.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.xjicloud.auth.JwtService;
import com.xjicloud.config.WorkerProperties;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkerQueueIsolationTest {

    // Verifies that polling assigns no job and clears any existing assignment.
    @Test
    void pollingLegacyWorkerReturnsNoJobAndResetsWorkerToIdle() {
        WorkerService workerService = new WorkerService(
                mock(WorkerNodeRepository.class),
                mock(JwtService.class),
                new WorkerProperties("test-secret", 60, 0)
        );
        WorkerNode worker = new WorkerNode();
        worker.setId(UUID.randomUUID());
        worker.setName("legacy-worker");
        worker.setStatus(WorkerStatus.BUSY);
        worker.setCurrentJobId(UUID.randomUUID());
        worker.setLastHeartbeat(Instant.now());

        assertThat(workerService.pollNextJob(worker)).isNull();
        assertThat(worker.getStatus()).isEqualTo(WorkerStatus.IDLE);
        assertThat(worker.getCurrentJobId()).isNull();
    }
}
