package com.xjicloud.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.admin.EciManagerClient;
import com.xjicloud.auth.JwtService;
import com.xjicloud.auth.UserAccount;
import com.xjicloud.auth.UserAccountRepository;
import com.xjicloud.common.BusinessException;
import com.xjicloud.job.dto.JobResponse;
import com.xjicloud.queue.RedisQueueService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;

/** Exercises the current training execution boundary of a dataset over the public API. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:training-execution-boundary;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "xjicloud.storage.root=./target/training-execution-boundary-storage",
        "xjicloud.eci-manager.scheduler-enabled=false",
        "xjicloud.eci-manager.api-key=test-only",
        "xjicloud.eci-manager.training-image=example.test/training:test",
        "xjicloud.admin.default-password=test-only-admin-password",
        "xjicloud.worker.shared-secret=test-only-worker-secret",
        "xjicloud.oss.endpoint=http://127.0.0.1:19000",
        "xjicloud.oss.region=us-east-1",
        "xjicloud.oss.bucket=dataset-test",
        "xjicloud.oss.presign-expiration-minutes=60",
        "xjicloud.oss.access-key=test-only",
        "xjicloud.oss.secret-key=test-only"
})
@AutoConfigureMockMvc
class TrainingExecutionBoundaryApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserAccountRepository users;
    @Autowired JwtService jwt;
    @Autowired DatasetService datasetService;
    @Autowired TrainingJobRepository jobs;
    @MockBean RedisQueueService queue;
    @MockBean EciManagerClient eci;
    private String authorization;
    private String projectId;
    private UserAccount user;

    /** Creates an isolated user and project through the public project API. */
    @BeforeEach
    void setUp() throws Exception {
        user = new UserAccount();
        user.setUsername("execution-" + UUID.randomUUID());
        user.setPasswordHash("test-only");
        user.setDisplayName("Execution test");
        user = users.saveAndFlush(user);
        authorization = "Bearer " + jwt.generateToken(user);
        projectId = postJson("/api/v1/projects", "{\"name\":\"Execution project\"}").path("id").asText();
    }

    /** Creates a dataset and marks its upload complete so training can start. */
    private String readyDataset(String name) throws Exception {
        JsonNode created = postJson("/api/v1/projects/" + projectId + "/datasets",
                "{\"name\":\"" + name + "\",\"files\":[{\"archivedName\":\"0001.jpg\","
                + "\"originalName\":\"photo.jpg\",\"contentType\":\"image/jpeg\",\"sizeBytes\":42}]}");
        String datasetId = created.path("datasetId").asText();
        postJson("/api/v1/datasets/" + datasetId + "/complete", "{}");
        return datasetId;
    }

    /** Sends an authenticated JSON request and returns its data. */
    private JsonNode postJson(String path, String body) throws Exception {
        String response = mvc.perform(post(path).servletPath(path).header("Authorization", authorization)
                .contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data");
    }

    /** Reads one training job through the public API. */
    private JsonNode job(String jobId) throws Exception {
        String path = "/api/v1/jobs/" + jobId;
        String response = mvc.perform(get(path).servletPath(path).header("Authorization", authorization))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data");
    }

    /** Reads the dataset rows of the current project. */
    private JsonNode rows() throws Exception {
        String path = "/api/v1/projects/" + projectId + "/datasets";
        String response = mvc.perform(get(path).servletPath(path).header("Authorization", authorization))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data");
    }

    @Test
    void everyStartAfterACancellationCreatesANewCurrentExecutionWithoutHistory() throws Exception {
        String datasetId = readyDataset("Executions");

        JsonNode first = postJson("/api/v1/datasets/" + datasetId + "/training", "{}");
        String jobId = first.path("id").asText();
        assertThat(jobId).isNotBlank();
        assertThat(first.path("executionId").asText()).isNotBlank();

        postJson("/api/v1/jobs/" + jobId + "/cancel", "{}");
        JsonNode restarted = postJson("/api/v1/datasets/" + datasetId + "/training", "{}");

        assertThat(restarted.path("id").asText()).as("the dataset keeps one current execution slot").isEqualTo(jobId);
        assertThat(restarted.path("status").asText()).isEqualTo("QUEUED");
        assertThat(restarted.path("executionId").asText())
                .as("a restarted execution has its own identity")
                .isNotBlank()
                .isNotEqualTo(first.path("executionId").asText());
        assertThat(job(jobId).path("executionId").asText()).isEqualTo(restarted.path("executionId").asText());
        JsonNode currentRows = rows();
        assertThat(currentRows).hasSize(1);
        assertThat(currentRows.get(0).path("job").path("executionId").asText())
                .isEqualTo(restarted.path("executionId").asText());
    }

    @Test
    void aSecondStartWhileTheCurrentExecutionIsActiveIsRejectedWithoutReplacingIt() throws Exception {
        String datasetId = readyDataset("Busy");
        JsonNode started = postJson("/api/v1/datasets/" + datasetId + "/training", "{}");
        String jobId = started.path("id").asText();
        String executionId = started.path("executionId").asText();

        String path = "/api/v1/datasets/" + datasetId + "/training";
        String body = mvc.perform(post(path).servletPath(path).header("Authorization", authorization)
                        .contentType("application/json").content("{}"))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(json.readTree(body).path("message").asText())
                .as("a repeated start must state that the dataset already has an active execution")
                .contains("进行中");
        JsonNode current = job(jobId);
        assertThat(current.path("status").asText()).isEqualTo("QUEUED");
        assertThat(current.path("executionId").asText()).isEqualTo(executionId);
        assertThat(rows()).hasSize(1);
        verify(queue, times(1)).enqueue(any());
    }

    /** Verifies that an authenticated legacy poll leaves the queued training job untouched. */
    @Test
    void legacyWorkerPollingLeavesTrainingJobQueued() throws Exception {
        String datasetId = readyDataset("Legacy worker polling");
        JsonNode started = postJson("/api/v1/datasets/" + datasetId + "/training", "{}");
        String jobId = started.path("id").asText();
        assertThat(started.path("status").asText()).isEqualTo("QUEUED");
        verify(queue).enqueue(UUID.fromString(jobId));

        String registerPath = "/api/v1/worker/register";
        String registration = mvc.perform(post(registerPath).servletPath(registerPath)
                        .header("X-Worker-Secret", "test-only-worker-secret")
                        .contentType("application/json").content("{\"name\":\"legacy-polling-test\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String workerToken = json.readTree(registration).path("data").path("token").asText();
        assertThat(workerToken).isNotBlank();

        String pollPath = "/api/v1/worker/jobs/next";
        String response = mvc.perform(get(pollPath).servletPath(pollPath)
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode poll = json.readTree(response);
        assertThat(poll.path("success").asBoolean()).isTrue();
        JsonNode data = poll.path("data");
        assertThat(data.isNull() || data.isMissingNode()).as("poll returns no job data").isTrue();
        verifyNoMoreInteractions(queue);

        assertThat(job(jobId).path("status").asText()).isEqualTo("QUEUED");
    }

    @Test
    void trainingSubmissionCarriesTheProviderOfTheCurrentExecution() throws Exception {
        String datasetId = readyDataset("Providers");
        String path = "/api/v1/datasets/" + datasetId + "/training";

        JsonNode aliyun = postJson(path, "{}");
        String jobId = aliyun.path("id").asText();
        assertThat(aliyun.path("provider").asText())
                .as("an old call that omits the provider still runs on Aliyun")
                .isEqualTo("ALIYUN");

        postJson("/api/v1/jobs/" + jobId + "/cancel", "{}");
        JsonNode autodl = postJson(path, "{\"provider\":\"AUTODL\"}");
        assertThat(autodl.path("provider").asText()).isEqualTo("AUTODL");
        assertThat(autodl.path("executionId").asText()).isNotEqualTo(aliyun.path("executionId").asText());
        assertThat(job(jobId).path("provider").asText()).isEqualTo("AUTODL");

        postJson("/api/v1/jobs/" + jobId + "/cancel", "{}");
        JsonNode fallback = postJson(path, "{}");
        assertThat(fallback.path("provider").asText())
                .as("a retry never silently reuses the previous provider")
                .isEqualTo("ALIYUN");
        assertThat(job(jobId).path("provider").asText()).isEqualTo("ALIYUN");
    }

    @Test
    void anOldCallWithoutAnyBodyStillStartsAnAliyunExecution() throws Exception {
        String datasetId = readyDataset("NoBody");
        String path = "/api/v1/datasets/" + datasetId + "/training";

        String response = mvc.perform(post(path).servletPath(path).header("Authorization", authorization))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(json.readTree(response).path("data").path("provider").asText()).isEqualTo("ALIYUN");
    }

    @Test
    void cancellingKeepsTheIdentityOfTheExecutionItCancels() throws Exception {
        String datasetId = readyDataset("CancelIdentity");
        JsonNode started = postJson("/api/v1/datasets/" + datasetId + "/training", "{}");
        String jobId = started.path("id").asText();

        JsonNode cancelled = postJson("/api/v1/jobs/" + jobId + "/cancel", "{}");

        assertThat(cancelled.path("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.path("executionId").asText()).isEqualTo(started.path("executionId").asText());
        assertThat(cancelled.path("provider").asText()).isEqualTo("ALIYUN");
        assertThat(job(jobId).path("executionId").asText()).isEqualTo(started.path("executionId").asText());
    }

    @Test
    void anUnknownProviderIsRejectedWithoutStartingAnExecution() throws Exception {
        String datasetId = readyDataset("UnknownProvider");
        String path = "/api/v1/datasets/" + datasetId + "/training";

        String body = mvc.perform(post(path).servletPath(path).header("Authorization", authorization)
                        .contentType("application/json").content("{\"provider\":\"NOPE\"}"))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(json.readTree(body).path("message").asText()).contains("NOPE");
        assertThat(rows().get(0).path("job").isNull()).as("nothing was started").isTrue();
    }

    @Test
    void everyExecutionUploadsToItsOwnArtifactKey() throws Exception {
        String datasetId = readyDataset("Artifacts");
        JsonNode first = postJson("/api/v1/datasets/" + datasetId + "/training", "{}");
        String jobId = first.path("id").asText();
        String firstExecution = first.path("executionId").asText();
        String firstKey = jobs.findById(UUID.fromString(jobId)).orElseThrow().getOutputOssKey();
        assertThat(firstKey).as("the artifact key belongs to the first execution").contains(firstExecution);

        postJson("/api/v1/jobs/" + jobId + "/cancel", "{}");
        JsonNode restarted = postJson("/api/v1/datasets/" + datasetId + "/training", "{}");
        String secondExecution = restarted.path("executionId").asText();
        String secondKey = jobs.findById(UUID.fromString(jobId)).orElseThrow().getOutputOssKey();

        assertThat(secondExecution).isNotEqualTo(firstExecution);
        assertThat(secondKey)
                .as("a retried execution must never reuse the previous artifact location")
                .isNotEqualTo(firstKey)
                .contains(secondExecution);
    }

    @Test
    void concurrentStartsKeepAtMostOneActiveExecution() throws Exception {
        UUID datasetId = UUID.fromString(readyDataset("Concurrent"));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch startTogether = new CountDownLatch(1);
        try {
            Callable<Object> start = () -> {
                ready.countDown();
                startTogether.await();
                try {
                    return datasetService.start(user, datasetId, TrainingProvider.ALIYUN);
                } catch (BusinessException rejected) {
                    return rejected;
                }
            };
            Future<Object> first = pool.submit(start);
            Future<Object> second = pool.submit(start);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            startTogether.countDown();
            List<Object> results = List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));

            assertThat(results).filteredOn(JobResponse.class::isInstance).hasSize(1);
            assertThat(results).filteredOn(BusinessException.class::isInstance).hasSize(1);
            BusinessException rejected = (BusinessException) results.stream()
                    .filter(BusinessException.class::isInstance).findFirst().orElseThrow();
            assertThat(rejected.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(jobs.findByDatasetId(datasetId)).isPresent();
            assertThat(rows()).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
