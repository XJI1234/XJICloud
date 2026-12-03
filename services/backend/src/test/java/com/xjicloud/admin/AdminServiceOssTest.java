package com.xjicloud.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.xjicloud.admin.dto.OssSyncStatus;
import com.xjicloud.admin.dto.UpdateOssConfigRequest;
import com.xjicloud.auth.UserAccountRepository;
import com.xjicloud.job.TrainingJobRepository;
import com.xjicloud.job.TrainingJobService;
import com.xjicloud.oss.OssStorageService;
import com.xjicloud.project.ProjectRepository;
import com.xjicloud.queue.RedisQueueService;
import com.xjicloud.worker.WorkerNodeRepository;
import com.xjicloud.worker.WorkerService;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AdminServiceOssTest {

    @Test
    void updateOssConfigRetriesCurrentCredentialSyncAndReturnsItsStatus() {
        OssStorageService ossStorageService = mock(OssStorageService.class);
        OssAccessCredentialService credentialService = mock(OssAccessCredentialService.class);
        OssSyncStatus sync = new OssSyncStatus(true, true, true, "8081 已同步");
        when(ossStorageService.getPublicConfig()).thenReturn(Map.of("bucket", "shared-bucket"));
        when(credentialService.syncCurrentCredential()).thenReturn(sync);
        AdminService service = new AdminService(
                mock(WorkerNodeRepository.class),
                mock(WorkerService.class),
                mock(RedisQueueService.class),
                mock(TrainingJobRepository.class),
                mock(TrainingJobService.class),
                ossStorageService,
                credentialService,
                mock(UserAccountRepository.class),
                mock(ProjectRepository.class)
        );

        var response = service.updateOssConfig(
                new UpdateOssConfigRequest(Map.of("bucket", "shared-bucket")),
                "admin"
        );

        verify(ossStorageService).updateConfig(Map.of("bucket", "shared-bucket"), "admin");
        verify(credentialService).syncCurrentCredential();
        assertSame(sync, response.sync());
        assertEquals("shared-bucket", response.config().get("bucket"));
    }
}
