package com.xjicloud.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.admin.EciManagerClient;
import com.xjicloud.admin.EciManagerTaskRequest;
import com.xjicloud.admin.EciManagerTaskResponse;
import com.xjicloud.admin.TrainingSettingsService;
import com.xjicloud.auth.UserAccount;
import com.xjicloud.common.BusinessException;
import com.xjicloud.config.EciManagerProperties;
import com.xjicloud.job.dto.JobResponse;
import com.xjicloud.oss.OssStorageService;
import com.xjicloud.project.ProjectService;
import com.xjicloud.queue.RedisQueueService;
import com.xjicloud.sse.JobProgressSseService;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.ResourceAccessException;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

@DataJpaTest
@Import({TrainingDispatchService.class, TrainingJobService.class, TrainingCloudDefaultsFixtures.Config.class})
@EnableConfigurationProperties(EciManagerProperties.class)
@TestPropertySource(properties = {
        "xjicloud.eci-manager.base-url=http://127.0.0.1:1",
        "xjicloud.eci-manager.api-key=test-eci-key",
        "xjicloud.eci-manager.training-image=registry.example.test/xjicloud/worker:test",
        "xjicloud.eci-manager.connect-timeout=125ms",
        "xjicloud.eci-manager.read-timeout=750ms",
        "training.clouds.autodl.max-steps=1000"
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TrainingDispatchServiceTest {

    @Autowired
    private TrainingJobRepository jobs;

    @Autowired
    private DatasetAssetRepository assets;

    @Autowired
    private TrainingDispatchService dispatchService;

    @Autowired
    private TrainingJobService jobService;

    @Autowired
    private EciManagerProperties eciProperties;

    @MockBean
    private ProjectService projectService;

    @MockBean
    private RedisQueueService queueService;

    @MockBean
    private EciManagerClient eciManagerClient;

    @MockBean
    private OssStorageService ossStorageService;

    @MockBean
    private JobProgressSseService sseService;

    @MockBean
    private ResourceLoader resourceLoader;

    @BeforeEach
    void clearRows() {
        assets.deleteAll();
        jobs.deleteAll();
        when(resourceLoader.getResource("classpath:3dgs-bootstrap.py"))
                .thenReturn(new ClassPathResource("3dgs-bootstrap.py"));
    }

    @Test
    void oldAmbiguousRequestWithoutSnapshotIsNotReplayed() {
        UUID jobId = queuedJob(1, "legacy-without-snapshot");
        TrainingJob job = jobs.findById(jobId).orElseThrow();
        job.setDispatchRequestSentAt(Instant.now().minusSeconds(60));
        jobs.saveAndFlush(job);
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId);
        dispatchService.dispatchNext();
        verify(eciManagerClient, never()).createTask(any());
        assertThat(jobs.findById(jobId).orElseThrow().getMessage()).contains("缺少快照");
    }

    @Test
    void oldAmbiguousCancelledRequestBindsExistingTaskAndConvergesCleanup() {
        UUID jobId = queuedJob(1, "legacy-cancel-reconcile");
        UUID taskId = UUID.randomUUID();
        TrainingJob job = jobs.findById(jobId).orElseThrow();
        job.setStatus(JobStatus.CANCELLED);
        job.setEciCancellationPending(true);
        job.setDispatchRequestSentAt(Instant.now().minusSeconds(60));
        jobs.saveAndFlush(job);
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId);
        when(eciManagerClient.getTaskByClientRequestId("legacy-cancel-reconcile"))
                .thenReturn(new EciManagerTaskResponse(taskId, "RUNNING"));
        when(eciManagerClient.cancelTask(taskId))
                .thenReturn(new EciManagerTaskResponse(taskId, "CANCELLED", null, null, null, true, null));
        dispatchService.dispatchNext();
        dispatchService.pollBoundJobs();
        TrainingJob reconciled = jobs.findById(jobId).orElseThrow();
        assertThat(reconciled.getEciTaskId()).isEqualTo(taskId);
        assertThat(reconciled.isEciCleanupConfirmed()).isTrue();
        assertThat(reconciled.isEciCancellationPending()).isFalse();
        verify(eciManagerClient, never()).createTask(any());
    }

    @Test
    void ambiguousCreateReusesTheOriginalSettingsAfterAdminChangesThem() {
        var settingsService = Mockito.mock(TrainingSettingsService.class);
        var original = new TrainingSettingsService.Settings(1000, true, true, TrainingProvider.ALIYUN,
                new TrainingSettingsService.Aliyun("registry.example/old:1", "", "ecs.old", 16, 60, 1, 8, 3600),
                new TrainingSettingsService.Autodl("image", java.util.List.of("A10"), 122, 1, 4, 8, 16, 32, 100, 9000, "Container", false, 3600));
        var updated = new TrainingSettingsService.Settings(2000, true, true, TrainingProvider.ALIYUN,
                new TrainingSettingsService.Aliyun("registry.example/new:1", "", "ecs.new", 16, 60, 1, 8, 3600), original.autodl());
        when(settingsService.get()).thenReturn(original, updated);
        dispatchService.setTrainingSettingsService(settingsService);
        try {
            UUID jobId = queuedJob(1, "snapshot-test");
            when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId).thenReturn(jobId);
            when(eciManagerClient.createTask(any()))
                    .thenThrow(new ResourceAccessException("response lost"))
                    .thenReturn(new EciManagerTaskResponse(UUID.randomUUID(), "STARTING"));
            dispatchService.dispatchNext();
            TrainingJob job = jobs.findById(jobId).orElseThrow();
            job.setDispatchNextAttemptAt(Instant.now().minusSeconds(1));
            jobs.saveAndFlush(job);
            dispatchService.dispatchNext();
            ArgumentCaptor<EciManagerTaskRequest> requests = ArgumentCaptor.forClass(EciManagerTaskRequest.class);
            verify(eciManagerClient, times(2)).createTask(requests.capture());
            assertThat(requests.getAllValues().get(1)).isEqualTo(requests.getAllValues().get(0));
            assertThat(requests.getValue().env()).containsEntry("MAX_STEPS", "1000");
            assertThat(requests.getValue().image()).isEqualTo("registry.example/old:1");
        } finally {
            dispatchService.setTrainingSettingsService(null);
        }
    }

    /** Confirms an Aliyun job binds once and sends the ECI request with dataset keys. */
    @Test
    void dispatchBindsOneEciTaskWithStoredDatasetKeysAndOneShotCommandOutsideDatabaseTransaction()
            throws IOException {
        UUID jobId = queuedJob(1, "request-key-1");
        saveAsset(jobId, "0001.jpg", expectedDatasetPrefix(jobId) + "images/0001.jpg");
        saveAsset(jobId, "0002.jpg", expectedDatasetPrefix(jobId) + "images/0002.jpg");
        UUID taskId = UUID.randomUUID();
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId).thenReturn(jobId);
        when(eciManagerClient.createTask(any())).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return new EciManagerTaskResponse(taskId, "STARTING");
        });

        dispatchService.dispatchNext();
        dispatchService.dispatchNext();

        TrainingJob persisted = jobs.findById(jobId).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(JobStatus.QUEUED);
        assertThat(persisted.getEciTaskId()).isEqualTo(taskId);
        assertThat(persisted.getOutputOssKey()).isEqualTo(expectedOutputKey(jobId));
        assertThat(persisted.getProvider()).isEqualTo(TrainingProvider.ALIYUN);
        assertThat(persisted.getClientRequestId()).isEqualTo("request-key-1");
        ArgumentCaptor<EciManagerTaskRequest> request = ArgumentCaptor.forClass(EciManagerTaskRequest.class);
        verify(eciManagerClient).createTask(request.capture());
        assertThat(request.getValue().provider()).isEqualTo("ECI");
        assertThat(request.getValue().clientRequestId()).isEqualTo("request-key-1");
        assertThat(request.getValue().image()).isEqualTo("registry.example.test/xjicloud/worker:test");
        assertThat(request.getValue().command()).containsExactly("/opt/3dgs/docker/entrypoint.sh");
        assertBootstrapInvocation(request.getValue().args());
        JsonNode task = new ObjectMapper().valueToTree(request.getValue());
        assertThat(task.path("cpu").asInt()).isEqualTo(16);
        assertThat(task.path("memory").asInt()).isEqualTo(60);
        assertThat(task.path("gpu").asInt()).isEqualTo(1);
        assertThat(task.path("instanceType").asText()).isEqualTo("ecs.gn7i-c16g1.4xlarge");
        assertThat(task.path("shmSize").asText()).isEqualTo("8Gi");
        assertThat(task.path("restartPolicy").asText()).isEqualTo("Never");
        assertThat(task.path("maxRuntimeSec").asInt()).isEqualTo(21600);
        JsonNode env = task.path("env");
        assertThat(env.path("ROOT_DIR").asText()).isEqualTo("/data");
        assertThat(env.path("BUILDING").asText()).isEqualTo("job-" + jobId);
        assertThat(env.path("MAX_STEPS").asText()).isEqualTo("15000");
        assertThat(env.path("DATA_FACTOR").asText()).isEqualTo("1");
        assertThat(env.path("PACKED").asText()).isEqualTo("1");
        assertThat(env.path("ANTIALIASED").asText()).isEqualTo("1");
        assertThat(env.path("MAX_LONG_EDGE").asText()).isEqualTo("2048");
        assertThat(env.path("EXPECTED_DRIVER_MAJOR").asText()).isEqualTo("550");
        assertThat(task.path("imageSnapshotId").isMissingNode() || task.path("imageSnapshotId").isNull())
                .isTrue();
        assertThat(request.getValue().storage().mode()).isEqualTo("keys");
        assertThat(request.getValue().storage().inputKeys()).containsExactly(
                expectedDatasetPrefix(jobId) + "images/0001.jpg",
                expectedDatasetPrefix(jobId) + "images/0002.jpg"
        );
        assertThat(request.getValue().storage().outputKey()).isEqualTo(expectedOutputKey(jobId));
        verify(eciManagerClient, times(1)).createTask(any());
        verify(sseService, never()).publish(jobId, JobStatus.RUNNING, 0, "training", "算力容器已开始训练");
    }

    @Test
    void boundQueuedTaskIsPolledAndOnlyBecomesRunningAfterEciReportsRunning() {
        UUID jobId = queuedJob(1, "bound-while-starting");
        UUID taskId = UUID.randomUUID();
        TrainingJob queued = jobs.findById(jobId).orElseThrow();
        queued.setEciTaskId(taskId);
        jobs.saveAndFlush(queued);
        when(eciManagerClient.getTask(taskId))
                .thenReturn(new EciManagerTaskResponse(taskId, "STARTING"))
                .thenReturn(new EciManagerTaskResponse(taskId, "RUNNING"));

        dispatchService.pollBoundJobs();

        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(JobStatus.QUEUED);

        dispatchService.pollBoundJobs();

        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(JobStatus.RUNNING);
        verify(eciManagerClient, times(2)).getTask(taskId);
    }

    @Test
    void startingSnapshotPersistsCloudStateAndPublishesLifecycleFieldsInRestResponse() {
        UUID jobId = queuedJob(1, "starting-snapshot");
        UUID taskId = UUID.randomUUID();
        Instant beforePoll = Instant.now().minusSeconds(30);
        TrainingJob queued = jobs.findById(jobId).orElseThrow();
        queued.setEciTaskId(taskId);
        queued.setUpdatedAt(beforePoll);
        jobs.saveAndFlush(queued);
        EciManagerTaskResponse startingSnapshot = snapshot(
                taskId, "STARTING", "Pending", "CREATE_IN_PROGRESS", "Instance is being created", false, null
        );
        when(eciManagerClient.getTask(taskId)).thenReturn(startingSnapshot);

        dispatchService.pollBoundJobs();

        TrainingJob persisted = jobs.findById(jobId).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(JobStatus.QUEUED);
        JsonNode entityJson = new ObjectMapper().findAndRegisterModules().valueToTree(persisted);
        assertThat(entityJson.path("computeStatus").asText()).isEqualTo("STARTING");
        assertThat(entityJson.path("cloudStatus").asText()).isEqualTo("CREATE_IN_PROGRESS");
        assertThat(entityJson.path("computeStatusReason").asText()).isEqualTo("Instance is being created");
        assertThat(entityJson.path("eciCleanupConfirmed").asBoolean()).isFalse();
        assertThat(persisted.getUpdatedAt()).isAfter(beforePoll);

        UserAccount owner = new UserAccount();
        owner.setId(persisted.getUserId());
        JsonNode restJson = new ObjectMapper().findAndRegisterModules()
                .valueToTree(jobService.getJob(owner, jobId));
        assertThat(restJson.path("computeStatus").asText()).isEqualTo("STARTING");
        assertThat(restJson.path("cloudStatus").asText()).isEqualTo("CREATE_IN_PROGRESS");
        assertThat(restJson.path("computeStatusReason").asText()).isEqualTo("Instance is being created");
        assertThat(restJson.path("cancellationPending").asBoolean()).isFalse();
        assertThat(restJson.path("cleanupPending").asBoolean()).isTrue();
        assertThat(restJson.path("updatedAt").isMissingNode()).isFalse();
    }

    @Test
    void bundledBootstrapResourceMatchesTheEciManagerScriptByteForByte() throws IOException {
        ClassPathResource bootstrap = new ClassPathResource("3dgs-bootstrap.py");

        assertThat(bootstrap.exists()).isTrue();
        try (var input = bootstrap.getInputStream()) {
            assertThat(input.readAllBytes()).containsExactly(Files.readAllBytes(
                    Path.of("..", "..", "eci-manager", "scripts", "3dgs-bootstrap.py")
            ));
        }
    }

    @Test
    void unreadableBootstrapKeepsQueuedJobRetryableWithoutCreatingAnEciTask() throws IOException {
        UUID jobId = queuedJob(1, "bootstrap-unreadable-key");
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId);
        Resource unreadableBootstrap = org.mockito.Mockito.mock(Resource.class);
        when(unreadableBootstrap.exists()).thenReturn(true);
        when(unreadableBootstrap.isReadable()).thenReturn(false);
        when(resourceLoader.getResource("classpath:3dgs-bootstrap.py")).thenReturn(unreadableBootstrap);

        dispatchService.dispatchNext();

        TrainingJob deferred = jobs.findById(jobId).orElseThrow();
        assertThat(deferred.getStatus()).isEqualTo(JobStatus.QUEUED);
        assertThat(deferred.getDispatchNextAttemptAt()).isAfter(Instant.now());
        verify(resourceLoader).getResource("classpath:3dgs-bootstrap.py");
        verify(eciManagerClient, never()).createTask(any());
    }

    @Test
    void bootstrapFailureReleasesClaimBeforeCancellationCanMarkAnEciRequestPending() {
        UUID jobId = queuedJob(1, "bootstrap-cancel-race-key");
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId);
        Resource unreadableBootstrap = org.mockito.Mockito.mock(Resource.class);
        when(unreadableBootstrap.exists()).thenReturn(true);
        when(unreadableBootstrap.isReadable()).thenAnswer(invocation -> {
            jobService.cancelJob(jobId);
            return false;
        });
        when(resourceLoader.getResource("classpath:3dgs-bootstrap.py")).thenReturn(unreadableBootstrap);

        dispatchService.dispatchNext();

        TrainingJob cancelled = jobs.findById(jobId).orElseThrow();
        assertThat(cancelled.getStatus()).isEqualTo(JobStatus.CANCELLED);
        assertThat(cancelled.isDispatchClaimActive()).isFalse();
        assertThat(cancelled.getDispatchClaimToken()).isNull();
        assertThat(cancelled.getDispatchClaimedAt()).isNull();
        assertThat(cancelled.isEciCancellationPending()).isFalse();
        dispatchService.recoverPendingJobs();
        verify(queueService, never()).enqueue(jobId);
        verify(eciManagerClient, never()).createTask(any());
    }

    @Test
    void ambiguousPostRetryReusesTheSameAttemptKeyAndDoesNotCreateASecondBinding() {
        UUID jobId = queuedJob(1, "stable-attempt-key");
        UUID taskId = UUID.randomUUID();
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId, jobId, null);
        when(eciManagerClient.createTask(any()))
                .thenThrow(new ResourceAccessException("timed out after request was accepted"))
                .thenReturn(new EciManagerTaskResponse(taskId, "STARTING"));

        dispatchService.dispatchNext();
        TrainingJob afterAmbiguousPost = jobs.findById(jobId).orElseThrow();
        assertThat(afterAmbiguousPost.getStatus()).isEqualTo(JobStatus.QUEUED);
        assertThat(afterAmbiguousPost.getDispatchClaimedAt()).isNotNull();
        assertThat(afterAmbiguousPost.getEciTaskId()).isNull();

        TrainingJob readyToRetry = jobs.findById(jobId).orElseThrow();
        readyToRetry.setDispatchNextAttemptAt(Instant.now().minusSeconds(1));
        jobs.saveAndFlush(readyToRetry);

        dispatchService.dispatchNext();

        TrainingJob persisted = jobs.findById(jobId).orElseThrow();
        assertThat(persisted.getEciTaskId()).isEqualTo(taskId);
        assertThat(persisted.getClientRequestId()).isEqualTo("stable-attempt-key");
        ArgumentCaptor<EciManagerTaskRequest> requests = ArgumentCaptor.forClass(EciManagerTaskRequest.class);
        verify(eciManagerClient, times(2)).createTask(requests.capture());
        assertThat(requests.getAllValues())
                .extracting(EciManagerTaskRequest::clientRequestId)
                .containsExactly("stable-attempt-key", "stable-attempt-key");
    }

    @Test
    void retryCreatesANewAttemptKeyForTheSameBusinessJob() {
        UUID jobId = queuedJob(3, "old-attempt-key");
        TrainingJob failed = jobs.findById(jobId).orElseThrow();
        failed.setStatus(JobStatus.FAILED);
        jobs.saveAndFlush(failed);
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId).thenReturn((UUID) null);
        when(eciManagerClient.createTask(any()))
                .thenReturn(new EciManagerTaskResponse(UUID.randomUUID(), "STARTING"));

        jobService.retryJob(jobId);
        dispatchService.dispatchNext();

        TrainingJob retried = jobs.findById(jobId).orElseThrow();
        assertThat(retried.getId()).isEqualTo(jobId);
        assertThat(retried.getDispatchAttempt()).isEqualTo(4);
        assertThat(retried.getClientRequestId()).isNotEqualTo("old-attempt-key");
        ArgumentCaptor<EciManagerTaskRequest> request = ArgumentCaptor.forClass(EciManagerTaskRequest.class);
        verify(eciManagerClient).createTask(request.capture());
        assertThat(request.getValue().clientRequestId()).isEqualTo(retried.getClientRequestId());
    }

    @Test
    void queuedDatabaseRowRepairsAnEmptyRedisListAfterAProcessInterruption() {
        UUID jobId = queuedJob(2, "interrupted-attempt-key");
        TrainingJob interrupted = jobs.findById(jobId).orElseThrow();
        interrupted.setDispatchClaimedAt(Instant.now().minusSeconds(3600));
        jobs.saveAndFlush(interrupted);
        when(queueService.queueDepth()).thenReturn(0L);

        dispatchService.recoverPendingJobs();

        verify(queueService).enqueue(jobId);
        assertThat(jobs.findById(jobId)).isPresent();
        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(JobStatus.QUEUED);
    }

    @Test
    void failedDispatchWaitsForBackoffBeforeRecoveryRequeuesIt() {
        UUID jobId = queuedJob(1, "retry-after-failure-key");
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId, jobId);
        when(eciManagerClient.createTask(any()))
                .thenThrow(new ResourceAccessException("ECI manager unavailable"));

        dispatchService.dispatchNext();
        dispatchService.dispatchNext();

        verify(queueService, never()).enqueue(jobId);
        verify(eciManagerClient, times(1)).createTask(any());
        dispatchService.recoverPendingJobs();
        verify(queueService, never()).enqueue(jobId);

        TrainingJob deferred = jobs.findById(jobId).orElseThrow();
        assertThat(deferred.getDispatchNextAttemptAt()).isAfter(Instant.now());
        deferred.setDispatchNextAttemptAt(Instant.now().minusSeconds(1));
        jobs.saveAndFlush(deferred);

        dispatchService.recoverPendingJobs();

        verify(queueService).enqueue(jobId);
    }

    @Test
    void onlyTheAttemptThatMadeThePostCanBindItsReturnedEciTask() {
        UUID jobId = queuedJob(5, "attempt-five-key");
        UUID staleTaskId = UUID.randomUUID();
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId).thenReturn((UUID) null);
        when(eciManagerClient.createTask(any())).thenAnswer(invocation -> {
            TrainingJob replaced = jobs.findById(jobId).orElseThrow();
            replaced.setDispatchAttempt(6);
            replaced.setClientRequestId("attempt-six-key");
            jobs.saveAndFlush(replaced);
            return new EciManagerTaskResponse(staleTaskId, "STARTING");
        });

        dispatchService.dispatchNext();

        TrainingJob current = jobs.findById(jobId).orElseThrow();
        assertThat(current.getStatus()).isEqualTo(JobStatus.QUEUED);
        assertThat(current.getEciTaskId()).isNull();
        assertThat(current.getDispatchAttempt()).isEqualTo(6);
        assertThat(current.getClientRequestId()).isEqualTo("attempt-six-key");
    }

    @Test
    void eciTerminalStatusUpdatesTheBusinessJobAndPublishesTheSameStatusToSse() {
        UUID jobId = queuedJob(1, "bound-key");
        UUID taskId = UUID.randomUUID();
        TrainingJob running = jobs.findById(jobId).orElseThrow();
        running.setStatus(JobStatus.RUNNING);
        running.setEciTaskId(taskId);
        jobs.saveAndFlush(running);
        // 云侧成功 + 清理已确认，才是最终成功
        when(eciManagerClient.getTask(taskId)).thenReturn(
                new EciManagerTaskResponse(taskId, "SUCCEEDED", null, null, null, true, null));

        dispatchService.pollBoundJobs();

        TrainingJob completed = jobs.findById(jobId).orElseThrow();
        assertThat(completed.getStatus()).isEqualTo(JobStatus.COMPLETED);
        assertThat(completed.getProgress()).isEqualTo(100);
        assertThat(completed.getOutputOssKey()).isEqualTo(expectedOutputKey(jobId));
        verify(sseService).publish(
                eq(jobId), eq(JobStatus.COMPLETED), eq(100), eq("completed"), eq("训练完成"),
                eq("SUCCEEDED"), isNull(), isNull(), eq(false), eq(false), any(Instant.class));
    }

    @ParameterizedTest
    @CsvSource({"FAILED,FAILED", "CANCELLED,CANCELLED"})
    void failedAndCancelledEciTerminalStatusesAreProjectedToBusinessStatus(
            String eciStatus,
            JobStatus expectedStatus
    ) {
        UUID jobId = queuedJob(1, "terminal-key");
        UUID taskId = UUID.randomUUID();
        TrainingJob running = jobs.findById(jobId).orElseThrow();
        running.setStatus(JobStatus.RUNNING);
        running.setEciTaskId(taskId);
        jobs.saveAndFlush(running);
        when(eciManagerClient.getTask(taskId)).thenReturn(new EciManagerTaskResponse(taskId, eciStatus));

        dispatchService.pollBoundJobs();

        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(expectedStatus);
        verify(sseService).publish(any(), eq(expectedStatus), anyInt(), any(), any(),
                eq(eciStatus), isNull(), isNull(), eq(false), eq(true), any(Instant.class));
    }

    @Test
    void stalePollCannotReplaceCancellationThatHappensDuringTheEciRequest() {
        UUID jobId = queuedJob(1, "cancelled-key");
        UUID taskId = UUID.randomUUID();
        TrainingJob running = jobs.findById(jobId).orElseThrow();
        running.setStatus(JobStatus.RUNNING);
        running.setEciTaskId(taskId);
        jobs.saveAndFlush(running);
        when(eciManagerClient.getTask(taskId)).thenAnswer(invocation -> {
            TrainingJob cancelled = jobs.findById(jobId).orElseThrow();
            cancelled.setStatus(JobStatus.CANCELLED);
            jobs.saveAndFlush(cancelled);
            return new EciManagerTaskResponse(taskId, "SUCCEEDED");
        });

        dispatchService.pollBoundJobs();

        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(JobStatus.CANCELLED);
        verify(sseService, never()).publish(jobId, JobStatus.COMPLETED, 100, "completed", "训练完成");
    }

    @Test
    void cancelRacingAnAcceptedPostKeepsCleanupPendingWhenConfirmationIsMissing() {
        UUID jobId = queuedJob(2, "accepted-before-cancel-key");
        UUID taskId = UUID.randomUUID();
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId).thenReturn(jobId).thenReturn(null);
        when(eciManagerClient.createTask(any())).thenAnswer(invocation -> {
            jobService.cancelJob(jobId);
            throw new ResourceAccessException("response lost after ECI accepted the task");
        }).thenReturn(new EciManagerTaskResponse(taskId, "STARTING"));
        when(eciManagerClient.cancelTask(taskId))
                .thenReturn(new EciManagerTaskResponse(taskId, "RUNNING"))
                .thenReturn(new EciManagerTaskResponse(taskId, "CANCELLED"));

        dispatchService.dispatchNext();

        TrainingJob cancelledWithoutBinding = jobs.findById(jobId).orElseThrow();
        assertThat(cancelledWithoutBinding.getStatus()).isEqualTo(JobStatus.CANCELLED);
        assertThat(cancelledWithoutBinding.getClientRequestId()).isEqualTo("accepted-before-cancel-key");
        assertThat(cancelledWithoutBinding.getEciTaskId()).isNull();
        assertThatThrownBy(() -> jobService.retryJob(jobId)).isInstanceOf(BusinessException.class);

        dispatchService.recoverPendingJobs();
        verify(queueService, never()).enqueue(jobId);
        TrainingJob dueForCancellationRecovery = jobs.findById(jobId).orElseThrow();
        assertThat(dueForCancellationRecovery.getDispatchNextAttemptAt()).isAfter(Instant.now());
        dueForCancellationRecovery.setDispatchNextAttemptAt(Instant.now().minusSeconds(1));
        jobs.saveAndFlush(dueForCancellationRecovery);
        dispatchService.recoverPendingJobs();
        dispatchService.dispatchNext();
        dispatchService.pollBoundJobs();
        dispatchService.pollBoundJobs();

        TrainingJob converged = jobs.findById(jobId).orElseThrow();
        assertThat(converged.getStatus()).isEqualTo(JobStatus.CANCELLED);
        assertThat(converged.getEciTaskId()).isEqualTo(taskId);
        assertThat(converged.isEciCancellationPending()).isTrue();
        verify(eciManagerClient, times(2)).createTask(any());
        verify(eciManagerClient, times(2)).cancelTask(taskId);
    }

    @Test
    void failedTaskWithoutCleanupConfirmationCannotBeDeletedOrRetried() {
        UUID jobId = queuedJob(1, "failed-with-live-cloud-resource");
        UUID taskId = UUID.randomUUID();
        TrainingJob running = jobs.findById(jobId).orElseThrow();
        running.setStatus(JobStatus.RUNNING);
        running.setEciTaskId(taskId);
        jobs.saveAndFlush(running);
        EciManagerTaskResponse failedSnapshot = snapshot(
                taskId, "FAILED", "Stopped", "DELETE_IN_PROGRESS", "Waiting for instance cleanup", false,
                "Insufficient capacity"
        );
        when(eciManagerClient.getTask(taskId)).thenReturn(failedSnapshot);

        dispatchService.pollBoundJobs();

        TrainingJob failed = jobs.findById(jobId).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(JobStatus.FAILED);
        assertThat(failed.getEciTaskId()).isEqualTo(taskId);
        assertThatThrownBy(() -> DatasetService.requireDeletable(failed)).isInstanceOf(BusinessException.class);
        assertThat(jobs.findById(jobId)).isPresent();
        assertThatThrownBy(() -> jobService.retryJob(jobId)).isInstanceOf(BusinessException.class);
        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(JobStatus.FAILED);
    }

    @Test
    void failedTaskContinuesPollingUntilCleanupIsConfirmedThenCanRetry() {
        UUID jobId = queuedJob(2, "failed-cleanup-recovery");
        UUID taskId = UUID.randomUUID();
        TrainingJob running = jobs.findById(jobId).orElseThrow();
        running.setStatus(JobStatus.RUNNING);
        running.setEciTaskId(taskId);
        jobs.saveAndFlush(running);
        EciManagerTaskResponse cleaningSnapshot = snapshot(taskId, "FAILED", "Stopped", "DELETE_IN_PROGRESS",
                "Cleanup pending", false, "Training failed");
        EciManagerTaskResponse cleanedSnapshot = snapshot(taskId, "FAILED", "Deleted", "DELETE_COMPLETE",
                "Instance removed", true, "Training failed");
        when(eciManagerClient.getTask(taskId)).thenReturn(cleaningSnapshot).thenReturn(cleanedSnapshot);

        dispatchService.pollBoundJobs();
        TrainingJob stillCleaning = jobs.findById(jobId).orElseThrow();
        assertThat(stillCleaning.getStatus()).isEqualTo(JobStatus.FAILED);
        assertThat(stillCleaning.getEciTaskId()).isEqualTo(taskId);

        dispatchService.pollBoundJobs();

        TrainingJob cleaned = jobs.findById(jobId).orElseThrow();
        JsonNode entityJson = new ObjectMapper().findAndRegisterModules().valueToTree(cleaned);
        assertThat(entityJson.path("eciCleanupConfirmed").asBoolean()).isTrue();
        assertThat(cleaned.getEciTaskId()).isEqualTo(taskId);
        verify(eciManagerClient, times(2)).getTask(taskId);

        jobService.retryJob(jobId);
        TrainingJob retried = jobs.findById(jobId).orElseThrow();
        assertThat(retried.getStatus()).isEqualTo(JobStatus.QUEUED);
        assertThat(retried.getDispatchAttempt()).isEqualTo(3);
        assertThat(retried.getEciTaskId()).isNull();
    }

    @Test
    void acceptedCancellationSurvivesRedisFailureAndDuplicateCancel() {
        UUID jobId = queuedJob(1, "cancel-with-redis-outage");
        UUID taskId = UUID.randomUUID();
        TrainingJob running = jobs.findById(jobId).orElseThrow();
        running.setStatus(JobStatus.RUNNING);
        running.setEciTaskId(taskId);
        jobs.saveAndFlush(running);
        org.mockito.Mockito.doThrow(new IllegalStateException("Redis unavailable"))
                .doNothing().when(queueService).remove(jobId);

        Throwable redisFailure = catchThrowable(() -> jobService.cancelJob(jobId));
        TrainingJob cancelled = jobs.findById(jobId).orElseThrow();
        assertThat(cancelled.getStatus()).isEqualTo(JobStatus.CANCELLED);
        assertThat(cancelled.isEciCancellationPending()).isTrue();
        assertThat(cancelled.getEciTaskId()).isEqualTo(taskId);
        assertThat(redisFailure).isNull();

        jobService.cancelJob(jobId);
        TrainingJob duplicate = jobs.findById(jobId).orElseThrow();
        assertThat(duplicate.getStatus()).isEqualTo(JobStatus.CANCELLED);
        assertThat(duplicate.isEciCancellationPending()).isTrue();
        assertThat(duplicate.getEciTaskId()).isEqualTo(taskId);
    }

    @Test
    void stalePollFromAnOlderAttemptCannotReplaceTheCurrentAttempt() {
        UUID jobId = queuedJob(4, "old-poll-attempt");
        UUID taskId = UUID.randomUUID();
        TrainingJob running = jobs.findById(jobId).orElseThrow();
        running.setStatus(JobStatus.RUNNING);
        running.setEciTaskId(taskId);
        jobs.saveAndFlush(running);
        when(eciManagerClient.getTask(taskId)).thenAnswer(invocation -> {
            TrainingJob current = jobs.findById(jobId).orElseThrow();
            current.setDispatchAttempt(5);
            current.setClientRequestId("new-attempt");
            current.setMessage("new attempt already accepted");
            jobs.saveAndFlush(current);
            return new EciManagerTaskResponse(taskId, "SUCCEEDED");
        });

        dispatchService.pollBoundJobs();

        TrainingJob current = jobs.findById(jobId).orElseThrow();
        assertThat(current.getDispatchAttempt()).isEqualTo(5);
        assertThat(current.getStatus()).isEqualTo(JobStatus.RUNNING);
        assertThat(current.getProgress()).isNotEqualTo(100);
        assertThat(current.getMessage()).isEqualTo("new attempt already accepted");
    }

    @Test
    void missingImageOrApiKeyLeavesTheJobVisibleAndQueuedForRetry() {
        UUID jobId = queuedJob(1, "missing-config-key");
        UUID taskId = UUID.randomUUID();
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId, jobId, jobId, jobId);
        when(eciManagerClient.createTask(any())).thenReturn(new EciManagerTaskResponse(taskId, "STARTING"));
        TrainingDispatchService missingImage = serviceWithProperties(new EciManagerProperties(
                "http://127.0.0.1:1", "test-key", Duration.ofMillis(125), Duration.ofMillis(750), ""));
        TrainingDispatchService missingApiKey = serviceWithProperties(new EciManagerProperties(
                "http://127.0.0.1:1", " ", Duration.ofMillis(125), Duration.ofMillis(750), "worker:test"));

        missingImage.dispatchNext();
        missingApiKey.dispatchNext();
        dispatchService.dispatchNext();

        assertThat(jobs.findById(jobId)).isPresent();
        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(JobStatus.QUEUED);
        assertThat(jobs.findById(jobId).orElseThrow().getDispatchNextAttemptAt()).isAfter(Instant.now());
        verify(eciManagerClient, never()).createTask(any());
        verify(queueService, never()).enqueue(jobId);
        dispatchService.recoverPendingJobs();
        verify(queueService, never()).enqueue(jobId);

        TrainingJob ready = jobs.findById(jobId).orElseThrow();
        ready.setDispatchNextAttemptAt(Instant.now().minusSeconds(1));
        jobs.saveAndFlush(ready);
        dispatchService.recoverPendingJobs();
        verify(queueService).enqueue(jobId);

        dispatchService.dispatchNext();

        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(JobStatus.QUEUED);
        verify(eciManagerClient).createTask(any());
    }

    @Test
    void cancelAndConfirmedCleanupKeepTheExecutionIdentityUntilANewRetryStarts() {
        UUID jobId = queuedJob(2, "identity-through-cancel");
        UUID taskId = UUID.randomUUID();
        TrainingJob running = jobs.findById(jobId).orElseThrow();
        running.setStatus(JobStatus.RUNNING);
        running.setEciTaskId(taskId);
        jobs.saveAndFlush(running);

        JobResponse cancelled = jobService.cancelJob(jobId);
        assertThat(cancelled.executionId()).isEqualTo("identity-through-cancel");
        assertThat(cancelled.provider()).isEqualTo(TrainingProvider.ALIYUN);

        EciManagerTaskResponse cleanupConfirmed = snapshot(
                taskId, "CANCELLED", "Deleted", "DELETE_COMPLETE", "Instance removed", true, null);
        when(eciManagerClient.cancelTask(taskId)).thenReturn(cleanupConfirmed);
        dispatchService.pollBoundJobs();

        TrainingJob cleaned = jobs.findById(jobId).orElseThrow();
        assertThat(cleaned.isEciCleanupConfirmed()).isTrue();
        assertThat(cleaned.getEciTaskId()).isEqualTo(taskId);
        assertThat(jobService.toResponse(cleaned).executionId()).isEqualTo("identity-through-cancel");
        assertThat(cleaned.getProvider()).isEqualTo(TrainingProvider.ALIYUN);

        JobResponse retried = jobService.retryJob(jobId, TrainingProvider.AUTODL);
        assertThat(retried.executionId()).isNotEqualTo("identity-through-cancel");
        assertThat(retried.provider()).isEqualTo(TrainingProvider.AUTODL);
        assertThat(retried.status()).isEqualTo(JobStatus.QUEUED);
    }

    @Test
    void aLateResultOfThePreviousExecutionCannotOverwriteTheRetriedExecution() {
        UUID jobId = queuedJob(1, "previous-execution-key");
        UUID taskId = UUID.randomUUID();
        TrainingJob running = jobs.findById(jobId).orElseThrow();
        running.setStatus(JobStatus.RUNNING);
        running.setEciTaskId(taskId);
        jobs.saveAndFlush(running);
        when(eciManagerClient.getTask(taskId)).thenAnswer(invocation -> {
            TrainingJob previous = jobs.findById(jobId).orElseThrow();
            previous.setStatus(JobStatus.CANCELLED);
            previous.setEciCleanupConfirmed(true);
            jobs.saveAndFlush(previous);
            jobService.retryJob(jobId, TrainingProvider.AUTODL);
            return new EciManagerTaskResponse(taskId, "SUCCEEDED");
        });

        dispatchService.pollBoundJobs();

        TrainingJob current = jobs.findById(jobId).orElseThrow();
        assertThat(current.getStatus()).isEqualTo(JobStatus.QUEUED);
        assertThat(current.getEciTaskId()).isNull();
        assertThat(current.getProgress()).isZero();
        assertThat(current.getProvider()).isEqualTo(TrainingProvider.AUTODL);
        assertThat(jobService.toResponse(current).executionId()).isNotEqualTo("previous-execution-key");
    }

    @Test
    void dispatchFillsTheArtifactKeyForTheCurrentExecutionWhenMissing() {
        UUID jobId = queuedJob(1, "artifact-fallback-key");
        TrainingJob job = jobs.findById(jobId).orElseThrow();
        job.setOutputOssKey(null);
        jobs.saveAndFlush(job);
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId).thenReturn((UUID) null);
        when(eciManagerClient.createTask(any()))
                .thenReturn(new EciManagerTaskResponse(UUID.randomUUID(), "STARTING"));
        when(ossStorageService.buildOutputKey(any(), any(), any(), any())).thenAnswer(invocation ->
                "projects/" + invocation.getArgument(0) + "/datasets/" + invocation.getArgument(1)
                        + "/jobs/" + invocation.getArgument(2) + "/" + invocation.getArgument(3) + "/model.ply");

        dispatchService.dispatchNext();

        TrainingJob dispatched = jobs.findById(jobId).orElseThrow();
        assertThat(dispatched.getOutputOssKey())
                .contains("artifact-fallback-key")
                .endsWith("/model.ply");
        ArgumentCaptor<EciManagerTaskRequest> request = ArgumentCaptor.forClass(EciManagerTaskRequest.class);
        verify(eciManagerClient).createTask(request.capture());
        assertThat(request.getValue().storage().outputKey()).isEqualTo(dispatched.getOutputOssKey());
    }

    @ParameterizedTest
    @CsvSource({"ALIYUN", "AUTODL"})
    void cloudSucceededWithoutConfirmedCleanupIsNotReportedAsCompleted(String provider) {
        UUID jobId = queuedJob(1, "cleanup-unconfirmed-key");
        UUID taskId = UUID.randomUUID();
        TrainingJob running = jobs.findById(jobId).orElseThrow();
        running.setStatus(JobStatus.RUNNING);
        running.setEciTaskId(taskId);
        running.setProvider(TrainingProvider.valueOf(provider));
        jobs.saveAndFlush(running);
        when(eciManagerClient.getTask(taskId)).thenReturn(
                new EciManagerTaskResponse(taskId, "SUCCEEDED", null, null, null, false, null));

        dispatchService.pollBoundJobs();

        TrainingJob job = jobs.findById(jobId).orElseThrow();
        assertThat(job.getStatus()).isNotEqualTo(JobStatus.COMPLETED);
        assertThat(job.getStatus()).isEqualTo(JobStatus.RUNNING);
        assertThat(job.getMessage()).contains("清理");
        assertThat(job.getProgress()).isNotEqualTo(100);
    }

    private EciManagerTaskResponse snapshot(
            UUID taskId,
            String status,
            String instanceStatus,
            String cloudStatus,
            String statusReason,
            boolean cleanupConfirmed,
            String failureReason
    ) {
        EciManagerTaskResponse response = Mockito.mock(EciManagerTaskResponse.class);
        when(response.id()).thenReturn(taskId);
        when(response.status()).thenReturn(status);
        stubSnapshotValue(response, "instanceStatus", instanceStatus);
        stubSnapshotValue(response, "cloudStatus", cloudStatus);
        stubSnapshotValue(response, "statusReason", statusReason);
        stubSnapshotValue(response, "cleanupConfirmed", cleanupConfirmed);
        stubSnapshotValue(response, "failureReason", failureReason);
        return response;
    }

    private void stubSnapshotValue(EciManagerTaskResponse response, String property, Object value) {
        Method accessor;
        try {
            accessor = EciManagerTaskResponse.class.getMethod(property);
        } catch (NoSuchMethodException ex) {
            throw new AssertionError("Task response must expose " + property, ex);
        }
        try {
            org.mockito.Mockito.when(accessor.invoke(response)).thenReturn(value);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Cannot stub task response property " + property, ex);
        }
    }

    @Test
    void dispatchUsesAutoDlContainerTemplateDefaultsForAutoDlJob() throws IOException {
        UUID jobId = queuedJob(1, "request-key-autodl");
        TrainingJob job = jobs.findById(jobId).orElseThrow();
        job.setProvider(TrainingProvider.AUTODL);
        jobs.saveAndFlush(job);
        UUID taskId = UUID.randomUUID();
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId);
        when(eciManagerClient.createTask(any())).thenReturn(new EciManagerTaskResponse(taskId, "STARTING"));

        dispatchService.dispatchNext();

        ArgumentCaptor<EciManagerTaskRequest> captured = ArgumentCaptor.forClass(EciManagerTaskRequest.class);
        verify(eciManagerClient).createTask(captured.capture());
        EciManagerTaskRequest request = captured.getValue();
        assertThat(request.provider()).isEqualTo("AUTODL");
        assertThat(request.image()).isEqualTo("image-fixture-001");
        assertThat(request.cpu()).isNull();
        assertThat(request.memory()).isNull();
        assertThat(request.instanceType()).isNull();
        assertThat(request.shmSize()).isNull();
        assertThat(request.restartPolicy()).isEqualTo("Never");
        assertThat(request.maxRuntimeSec()).isEqualTo(21600);
        assertThat(request.command()).containsExactly("/opt/3dgs/docker/entrypoint.sh");
        assertBootstrapInvocation(request.args());
        assertThat(request.env().get("ROOT_DIR")).isEqualTo("/data");
        assertThat(request.env().get("MAX_STEPS")).isEqualTo("1000");
        assertThat(request.storage().mode()).isEqualTo("keys");
        EciManagerTaskRequest.Autodl autodl = request.autodl();
        assertThat(autodl.imageUuid()).isEqualTo("image-fixture-001");
        assertThat(autodl.gpuNameSet()).containsExactly("RTX 4090");
        assertThat(autodl.cudaVersion()).isEqualTo(118);
        assertThat(autodl.gpuCount()).isEqualTo(1);
        assertThat(autodl.cpuNumFrom()).isEqualTo(4);
        assertThat(autodl.cpuNumTo()).isEqualTo(16);
        assertThat(autodl.memorySizeFromGiB()).isEqualTo(16);
        assertThat(autodl.memorySizeToGiB()).isEqualTo(64);
        assertThat(autodl.priceFromMilli()).isEqualTo(100);
        assertThat(autodl.priceToMilli()).isEqualTo(9000);
        assertThat(autodl.deploymentType()).isEqualTo("Container");
        assertThat(autodl.reuseContainer()).isTrue();
        // 线上字段名必须与 eci-manager 的 AutodlDeploymentSpec 完全一致（Jackson 大小写敏感）
        JsonNode wireAutodl = new ObjectMapper().valueToTree(request).path("autodl");
        assertThat(wireAutodl.path("imageUuid").asText()).isEqualTo("image-fixture-001");
        assertThat(wireAutodl.path("gpuNameSet").get(0).asText()).isEqualTo("RTX 4090");
        assertThat(wireAutodl.path("cudaVersion").asInt()).isEqualTo(118);
        assertThat(wireAutodl.path("cpuNumFrom").asInt()).isEqualTo(4);
        assertThat(wireAutodl.path("memorySizeFromGiB").asInt()).isEqualTo(16);
        assertThat(wireAutodl.path("memorySizeToGiB").asInt()).isEqualTo(64);
        assertThat(wireAutodl.path("priceFromMilli").asInt()).isEqualTo(100);
        assertThat(wireAutodl.path("deploymentType").asText()).isEqualTo("Container");
        assertThat(jobs.findById(jobId).orElseThrow().getEciTaskId()).isEqualTo(taskId);
    }

    @Test
    void dispatchDefersWithVisibleReasonWhenAutoDlDefaultsMissing() {
        UUID jobId = queuedJob(1, "request-key-autodl-missing");
        TrainingJob job = jobs.findById(jobId).orElseThrow();
        job.setProvider(TrainingProvider.AUTODL);
        jobs.saveAndFlush(job);
        when(queueService.dequeueBlocking(anyLong())).thenReturn(jobId);

        serviceWithDefaults(eciProperties, TrainingCloudDefaultsFixtures.missingAutodlReader()).dispatchNext();

        verify(eciManagerClient, never()).createTask(any());
        TrainingJob persisted = jobs.findById(jobId).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(JobStatus.QUEUED);
        assertThat(persisted.getEciTaskId()).isNull();
        assertThat(persisted.getMessage()).contains("默认配置不可用: AutoDL 默认配置缺失: training.clouds.image-uuid");
        assertThat(persisted.getDispatchNextAttemptAt()).isNotNull();
    }

    private TrainingDispatchService serviceWithDefaults(
            EciManagerProperties properties, TrainingCloudDefaultsReader defaults) {
        return new TrainingDispatchService(
                jobs,
                assets,
                queueService,
                eciManagerClient,
                ossStorageService,
                properties,
                sseService,
                new DefaultResourceLoader(),
                null,
                defaults
        );
    }

    private UUID queuedJob(int attempt, String clientRequestId) {
        UUID jobId = UUID.randomUUID();
        TrainingJob job = new TrainingJob();
        job.setId(jobId);
        job.setProjectId(UUID.randomUUID());
        job.setDatasetId(UUID.randomUUID());
        job.setUserId(UUID.randomUUID());
        job.setName("dispatch-test");
        job.setStatus(JobStatus.QUEUED);
        job.setStage("queued");
        job.setOutputOssKey("projects/" + job.getProjectId() + "/datasets/" + job.getDatasetId()
                + "/jobs/" + jobId + "/model.ply");
        job.setDispatchAttempt(attempt);
        job.setClientRequestId(clientRequestId);
        job.setCreatedAt(Instant.now());
        job.setUpdatedAt(Instant.now());
        jobs.saveAndFlush(job);
        return jobId;
    }

    /** Derives the confirmed dataset prefix from the job identities. */
    private String expectedDatasetPrefix(UUID jobId) {
        TrainingJob job = jobs.findById(jobId).orElseThrow();
        return "projects/" + job.getProjectId() + "/datasets/" + job.getDatasetId() + "/";
    }

    /** Derives the confirmed output key independently of the stored output key. */
    private String expectedOutputKey(UUID jobId) {
        return expectedDatasetPrefix(jobId) + "jobs/" + jobId + "/model.ply";
    }

    private void saveAsset(UUID jobId, String name, String key) {
        DatasetAsset asset = new DatasetAsset();
        asset.setDatasetId(jobs.findById(jobId).orElseThrow().getDatasetId());
        asset.setFileName(name);
        asset.setOssKey(key);
        asset.setSizeBytes(10);
        asset.setContentType("image/jpeg");
        assets.saveAndFlush(asset);
    }

    private TrainingDispatchService serviceWithProperties(EciManagerProperties properties) {
        return new TrainingDispatchService(
                jobs,
                assets,
                queueService,
                eciManagerClient,
                ossStorageService,
                properties,
                sseService,
                new org.springframework.core.io.DefaultResourceLoader(),
                null,
                TrainingCloudDefaultsFixtures.reader()
        );
    }

    private void assertBootstrapInvocation(java.util.List<String> args) throws IOException {
        assertThat(args).hasSize(2);
        assertThat(args.get(0)).isEqualTo("shell");
        Matcher matcher = Pattern.compile(
                "^python3 -c 'import base64; exec\\(base64\\.b64decode\\(\\\"([A-Za-z0-9+/=]+)\\\"\\)\\.decode\\(\\)\\)'$"
        ).matcher(args.get(1));
        assertThat(matcher.matches()).isTrue();
        byte[] injectedBootstrap = Base64.getDecoder().decode(matcher.group(1));
        try (var input = new ClassPathResource("3dgs-bootstrap.py").getInputStream()) {
            assertThat(injectedBootstrap).containsExactly(input.readAllBytes());
        }
    }
}
