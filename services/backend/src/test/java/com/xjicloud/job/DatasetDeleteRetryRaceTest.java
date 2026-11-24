package com.xjicloud.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import com.xjicloud.admin.EciManagerClient;
import com.xjicloud.auth.UserAccount;
import com.xjicloud.auth.UserAccountRepository;
import com.xjicloud.common.BusinessException;
import com.xjicloud.job.dto.CreateDatasetRequest;
import com.xjicloud.job.dto.DatasetFileRequest;
import com.xjicloud.model.LocalFileStoreService;
import com.xjicloud.model.ModelUploadSessionService;
import com.xjicloud.oss.OssStorageService;
import com.xjicloud.project.ProjectRepository;
import com.xjicloud.project.ProjectService;
import com.xjicloud.project.dto.CreateProjectRequest;
import com.xjicloud.queue.RedisQueueService;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.Advised;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.http.HttpStatus;

/** Reproduces deletion racing an administrator retry in separate transactions. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:dataset-delete-retry-race;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "xjicloud.eci-manager.scheduler-enabled=false",
        "xjicloud.admin.default-password=test-only-admin-password"
})
class DatasetDeleteRetryRaceTest {
    @Autowired UserAccountRepository users;
    @Autowired ProjectRepository projects;
    @Autowired DatasetRepository datasets;
    @Autowired DatasetAssetRepository assets;
    @Autowired ProjectService projectService;
    @Autowired DatasetService datasetService;
    @Autowired TrainingJobService training;
    @Autowired TrainingJobRepository jobs;
    @MockBean OssStorageService oss;
    @MockBean RedisQueueService queue;
    @MockBean EciManagerClient eci;
    @MockBean LocalFileStoreService localFiles;
    @MockBean ModelUploadSessionService uploadSessions;
    private final Set<String> objects = ConcurrentHashMap.newKeySet();
    private UserAccount user;
    private UUID projectId;
    private UUID datasetId;
    private UUID jobId;
    private String imageKey;

    /** Creates a stopped job and an isolated cloud object. */
    @BeforeEach
    void setUp() {
        when(oss.buildDatasetPrefix(any(UUID.class), any(UUID.class))).thenAnswer(call ->
                "projects/" + call.getArgument(0) + "/datasets/" + call.getArgument(1) + "/");
        when(oss.buildDatasetImageKey(any(UUID.class), any(UUID.class), anyString())).thenAnswer(call ->
                "projects/" + call.getArgument(0) + "/datasets/" + call.getArgument(1) + "/images/" + call.getArgument(2));
        when(oss.buildOutputKey(any(UUID.class), any(UUID.class), any(UUID.class), anyString())).thenReturn("output.ply");
        when(oss.presignPutUrl(anyString(), anyString())).thenReturn("https://storage.invalid/upload");
        doAnswer(call -> { String prefix = call.getArgument(0); objects.removeIf(key -> key.startsWith(prefix)); return null; })
                .when(oss).deletePrefix(anyString());
        objects.clear();
        user = new UserAccount();
        user.setUsername("race-" + UUID.randomUUID());
        user.setPasswordHash("test-only");
        user.setDisplayName("Race test");
        user = users.saveAndFlush(user);
        projectId = projectService.createProject(user, new CreateProjectRequest("Race project", "")).id();
        datasetId = datasetService.create(user, projectId, new CreateDatasetRequest("Photos",
                List.of(new DatasetFileRequest("0001.jpg", "photo.jpg", "image/jpeg", 42)))).datasetId();
        datasetService.complete(user, datasetId);
        jobId = datasetService.start(user, datasetId).id();
        training.cancelJob(jobId);
        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(JobStatus.CANCELLED);
        imageKey = "projects/" + projectId + "/datasets/" + datasetId + "/images/0001.jpg";
        objects.add(imageKey);
    }

    /** Lets retry commit while deletion waits immediately before its first locked job query. */
    @ParameterizedTest
    @ValueSource(strings = {"DATASET", "PROJECT"})
    void committedRetryPreventsConcurrentDeletion(String target) throws Exception {
        CountDownLatch beforeLockedRead = new CountDownLatch(1);
        CountDownLatch retryCommitted = new CountDownLatch(1);
        String queryName = target.equals("DATASET") ? "findForUpdateByDatasetId" : "findForUpdateByProjectId";
        MethodInterceptor pauseBeforeLockedQuery = invocation -> {
            if (Thread.currentThread().getName().equals("delete-race") && invocation.getMethod().getName().equals(queryName)) {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                beforeLockedRead.countDown();
                if (!retryCommitted.await(10, TimeUnit.SECONDS)) throw new AssertionError("retry did not commit");
            }
            return invocation.proceed();
        };
        Advised repositoryProxy = (Advised) jobs;
        repositoryProxy.addAdvice(0, pauseBeforeLockedQuery);
        ExecutorService executor = Executors.newSingleThreadExecutor(r -> new Thread(r, "delete-race"));
        try {
            CompletableFuture<Throwable> deletion = CompletableFuture.supplyAsync(() -> {
                try {
                    if (target.equals("DATASET")) datasetService.delete(user, datasetId);
                    else projectService.deleteProject(user, projectId);
                    return null;
                } catch (Throwable failure) { return failure; }
            }, executor);
            if (!beforeLockedRead.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("deletion did not reach locked job read", deletion.get(5, TimeUnit.SECONDS));
            }
            try {
                assertThat(training.retryJob(jobId).status()).isEqualTo(JobStatus.QUEUED);
                assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(JobStatus.QUEUED);
            } finally {
                retryCommitted.countDown();
            }
            Throwable failure = deletion.get(15, TimeUnit.SECONDS);
            SoftAssertions softly = new SoftAssertions();
            softly.assertThat(failure).as("deletion must reject active training").isInstanceOf(BusinessException.class);
            if (failure instanceof BusinessException business) {
                softly.assertThat(business.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            }
            softly.assertThat(projects.existsById(projectId)).as("project remains").isTrue();
            softly.assertThat(datasets.existsById(datasetId)).as("dataset remains").isTrue();
            softly.assertThat(assets.findByDatasetIdOrderByFileNameAsc(datasetId)).as("asset remains").hasSize(1);
            var current = jobs.findById(jobId);
            softly.assertThat(current).as("queued job remains").isPresent();
            current.ifPresent(job -> softly.assertThat(job.getStatus()).isEqualTo(JobStatus.QUEUED));
            softly.assertThat(objects).as("cloud input remains").contains(imageKey);
            softly.assertAll();
        } finally {
            retryCommitted.countDown();
            executor.shutdownNow();
            try {
                assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                repositoryProxy.removeAdvice(pauseBeforeLockedQuery);
            }
        }
    }
}
