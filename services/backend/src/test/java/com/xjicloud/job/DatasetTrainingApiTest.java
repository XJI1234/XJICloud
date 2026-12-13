package com.xjicloud.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.admin.EciManagerClient;
import com.xjicloud.admin.EciManagerTaskRequest;
import com.xjicloud.admin.EciManagerTaskResponse;
import com.xjicloud.admin.TrainingSettingsService;
import com.xjicloud.config.SystemConfigRepository;
import com.xjicloud.auth.JwtService;
import com.xjicloud.auth.UserAccount;
import com.xjicloud.auth.UserAccountRepository;
import com.xjicloud.queue.RedisQueueService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

/** Exercises the dataset and training HTTP contract without external services. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:dataset-training-api;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "xjicloud.storage.root=./target/dataset-training-api-storage",
        "xjicloud.eci-manager.scheduler-enabled=false",
        "xjicloud.eci-manager.api-key=test-only",
        "xjicloud.eci-manager.training-image=example.test/training:test",
        "xjicloud.admin.default-password=test-only-admin-password",
        "xjicloud.oss.endpoint=http://127.0.0.1:19000",
        "xjicloud.oss.region=us-east-1",
        "xjicloud.oss.bucket=dataset-test",
        "xjicloud.oss.presign-expiration-minutes=60",
        "xjicloud.oss.access-key=test-only",
        "xjicloud.oss.secret-key=test-only"
})
@AutoConfigureMockMvc
class DatasetTrainingApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserAccountRepository users;
    @Autowired JwtService jwt;
    @Autowired TrainingDispatchService dispatch;
    @Autowired TrainingSettingsService settings;
    @Autowired SystemConfigRepository systemConfig;
    @MockBean RedisQueueService queue;
    @MockBean EciManagerClient eci;
    private String authorization;
    private String projectId;

    /** Creates an isolated user and project through the public project API. */
    @BeforeEach
    void setUp() throws Exception {
        systemConfig.deleteById(TrainingSettingsService.KEY);
        UserAccount user = new UserAccount();
        user.setUsername("dataset-" + UUID.randomUUID());
        user.setPasswordHash("test-only");
        user.setDisplayName("Dataset test");
        user = users.saveAndFlush(user);
        authorization = "Bearer " + jwt.generateToken(user);
        JsonNode response = postJson("/api/v1/projects", "{\"name\":\"Test project\"}");
        projectId = response.path("id").asText();
        assertThat(projectId).isNotBlank();
    }

    @Test
    void providerPolicyIgnoresLegacyExplicitChoice() throws Exception {
        var view = settings.view();
        var s = view.settings();
        var validAutodl = new TrainingSettingsService.Autodl("test-image", java.util.List.of("A10"), 122,
                1, 4, 8, 16, 32, 1, 10000, "Container", false, 3600, 1000);
        settings.save(new TrainingSettingsService.Update(new TrainingSettingsService.Settings(
                s.maxSteps(), false, true, TrainingProvider.AUTODL, s.aliyun(), validAutodl), view.revision()));
        String id = createDataset("Provider policy").path("datasetId").asText();
        postJson("/api/v1/datasets/" + id + "/complete", "{}");
        String path = "/api/v1/datasets/" + id + "/training";
        mvc.perform(post(path).servletPath(path).header("Authorization", authorization)
                .contentType("application/json").content("{\"provider\":\"ALIYUN\"}"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.provider").value("AUTODL"));
    }

    @Test
    void concurrentFirstSettingsSaveCannotOverwriteAnotherAdministrator() throws Exception {
        var view = settings.view();
        var s = view.settings();
        var autodl = new TrainingSettingsService.Autodl("test-image", java.util.List.of("A10"), 122,
                1, 4, 8, 16, 32, 1, 10000, "Container", false, 3600, 1000);
        var updated = new TrainingSettingsService.Settings(1000, false, true, TrainingProvider.AUTODL, s.aliyun(), autodl);
        var start = new java.util.concurrent.CountDownLatch(1);
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> save = () -> {
                start.await();
                try { settings.save(new TrainingSettingsService.Update(updated, view.revision())); return true; }
                catch (com.xjicloud.common.BusinessException ex) { return false; }
            };
            var first = executor.submit(save);
            var second = executor.submit(save);
            start.countDown();
            assertThat(java.util.List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        } finally { executor.shutdownNow(); }
    }

    /** Creates a dataset and returns the public response. */
    private JsonNode createDataset(String name) throws Exception {
        return postJson("/api/v1/projects/" + projectId + "/datasets",
                "{\"name\":\"" + name + "\",\"files\":[{\"archivedName\":\"0001.jpg\","
                + "\"originalName\":\"photo.jpg\",\"contentType\":\"image/jpeg\",\"sizeBytes\":42}]}");
    }

    /** Sends an authenticated JSON request and returns its data. */
    private JsonNode postJson(String path, String body) throws Exception {
        String response = mvc.perform(post(path).servletPath(path).header("Authorization", authorization)
                .contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data");
    }

    /** Reads the dataset rows for the current project. */
    private JsonNode rows() throws Exception {
        String path = "/api/v1/projects/" + projectId + "/datasets";
        String response = mvc.perform(get(path).servletPath(path).header("Authorization", authorization))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data");
    }

    @Test
    void uploadedDatasetIsVisibleAndCompletingItDoesNotStartTraining() throws Exception {
        JsonNode created = createDataset("First");
        String id = created.path("datasetId").asText();
        assertThat(id).isNotBlank();
        assertThat(created.has("jobId")).isFalse();
        JsonNode uploading = rows().get(0);
        assertThat(uploading.path("status").asText()).isEqualTo("UPLOADING");
        assertThat(uploading.path("imageCount").asInt()).isEqualTo(1);
        assertThat(uploading.path("sizeBytes").asLong()).isEqualTo(42);
        assertThat(uploading.path("job").isNull()).isTrue();
        postJson("/api/v1/datasets/" + id + "/complete", "{}");
        JsonNode ready = rows().get(0);
        assertThat(ready.path("status").asText()).isEqualTo("READY");
        assertThat(ready.path("job").isNull()).isTrue();
        verify(queue, never()).enqueue(any());
        verify(eci, never()).createTask(any());
    }

    @Test
    void startingAndStoppingTrainingKeepsDatasetAndReusesJob() throws Exception {
        String id = createDataset("Reusable").path("datasetId").asText();
        assertThat(id).isNotBlank();
        postJson("/api/v1/datasets/" + id + "/complete", "{}");
        assertThat(postJson("/api/v1/datasets/" + id + "/training", "{}").path("provider").asText())
                .isEqualTo("AUTODL");
        JsonNode first = rows().get(0).path("job");
        String jobId = first.path("id").asText();
        assertThat(jobId).isNotBlank();
        assertThat(first.path("status").asText()).isEqualTo("QUEUED");
        verify(queue).enqueue(UUID.fromString(jobId));
        postJson("/api/v1/jobs/" + jobId + "/cancel", "{}");
        assertThat(rows().get(0).path("job").path("status").asText()).isEqualTo("CANCELLED");
        postJson("/api/v1/datasets/" + id + "/training", "{}");
        JsonNode restarted = rows().get(0);
        assertThat(restarted.path("status").asText()).isEqualTo("READY");
        assertThat(restarted.path("job").path("id").asText()).isEqualTo(jobId);
        assertThat(restarted.path("job").path("status").asText()).isEqualTo("QUEUED");
        verify(queue, org.mockito.Mockito.times(2)).enqueue(UUID.fromString(jobId));
    }

    @Test
    void dispatchUsesDatasetAssetsAndProjectsTheCloudCompletion() throws Exception {
        String datasetId = createDataset("Dispatch").path("datasetId").asText();
        assertThat(datasetId).isNotBlank();
        postJson("/api/v1/datasets/" + datasetId + "/complete", "{}");
        postJson("/api/v1/datasets/" + datasetId + "/training", "{\"provider\":\"ALIYUN\"}");
        String jobId = rows().get(0).path("job").path("id").asText();
        String executionId = rows().get(0).path("job").path("executionId").asText();
        assertThat(executionId).isNotBlank();
        UUID taskId = UUID.randomUUID();
        when(queue.dequeueBlocking(anyLong())).thenReturn(UUID.fromString(jobId));
        when(eci.createTask(any())).thenReturn(new EciManagerTaskResponse(taskId, "RUNNING"));
        dispatch.dispatchNext();
        ArgumentCaptor<EciManagerTaskRequest> request = ArgumentCaptor.forClass(EciManagerTaskRequest.class);
        verify(eci).createTask(request.capture());
        String prefix = "projects/" + projectId + "/datasets/" + datasetId + "/";
        assertThat(request.getValue().storage().inputKeys()).containsExactly(prefix + "images/0001.jpg");
        assertThat(request.getValue().storage().outputKey())
                .isEqualTo(prefix + "jobs/" + jobId + "/" + executionId + "/model.ply");
        String path = "/api/v1/jobs/" + jobId;
        String running = mvc.perform(get(path).servletPath(path).header("Authorization", authorization))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(running).path("data").path("status").asText()).isEqualTo("RUNNING");
        when(eci.getTask(taskId)).thenReturn(
                new EciManagerTaskResponse(taskId, "SUCCEEDED", null, null, null, true, null));
        dispatch.pollBoundJobs();
        String completed = mvc.perform(get(path).servletPath(path).header("Authorization", authorization))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(completed).path("data").path("status").asText()).isEqualTo("COMPLETED");
    }

    @Test
    void datasetsInOneProjectHaveDistinctProjectScopedUploadKeys() throws Exception {
        JsonNode first = createDataset("First");
        JsonNode second = createDataset("Second");
        String firstId = first.path("datasetId").asText();
        String secondId = second.path("datasetId").asText();
        assertThat(firstId).isNotBlank().isNotEqualTo(secondId);
        assertThat(first.path("uploads").get(0).path("ossKey").asText())
                .isEqualTo("projects/" + projectId + "/datasets/" + firstId + "/images/0001.jpg");
        assertThat(second.path("uploads").get(0).path("ossKey").asText())
                .isEqualTo("projects/" + projectId + "/datasets/" + secondId + "/images/0001.jpg");
        assertThat(rows()).hasSize(2);
    }
}
