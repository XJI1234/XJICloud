package com.xjicloud.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.admin.EciManagerClient;
import com.xjicloud.auth.JwtService;
import com.xjicloud.auth.UserAccount;
import com.xjicloud.auth.UserAccountRepository;
import com.xjicloud.oss.OssStorageService;
import com.xjicloud.project.ProjectRepository;
import com.xjicloud.queue.RedisQueueService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

/** Verifies retired routes cannot invoke the old upload and job lifecycle. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:legacy-endpoints-removal;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "xjicloud.eci-manager.scheduler-enabled=false",
        "xjicloud.admin.default-password=test-only-admin-password",
        "xjicloud.oss.endpoint=http://127.0.0.1:19000",
        "xjicloud.oss.region=us-east-1",
        "xjicloud.oss.bucket=dataset-test",
        "xjicloud.oss.presign-expiration-minutes=60",
        "xjicloud.oss.access-key=test-only",
        "xjicloud.oss.secret-key=test-only"
})
@AutoConfigureMockMvc
class LegacyDatasetEndpointsRemovalTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserAccountRepository users;
    @Autowired ProjectRepository projects;
    @Autowired DatasetRepository datasets;
    @Autowired TrainingJobRepository jobs;
    @Autowired JwtService jwt;
    @MockBean RedisQueueService queue;
    @MockBean EciManagerClient eci;
    @MockBean OssStorageService oss;
    private String authorization;
    private UUID projectId;
    private UUID ownerId;

    /** Creates an authenticated owner and project in an in-memory database. */
    @BeforeEach
    void setUp() throws Exception {
        when(oss.buildDatasetPrefix(any(UUID.class), any(UUID.class))).thenReturn("projects/test/datasets/test/");
        when(oss.buildDatasetImageKey(any(UUID.class), any(UUID.class), anyString())).thenReturn("projects/test/datasets/test/images/0001.jpg");
        when(oss.buildOutputKey(any(UUID.class), any(UUID.class), any(UUID.class), anyString()))
                .thenReturn("projects/test/datasets/test/jobs/test/model.ply");
        when(oss.presignPutUrl(anyString(), anyString())).thenReturn("https://oss.invalid/upload");
        UserAccount user = new UserAccount();
        user.setUsername("legacy-" + UUID.randomUUID());
        user.setPasswordHash("test-only");
        user.setDisplayName("Legacy test");
        user = users.saveAndFlush(user);
        ownerId = user.getId();
        authorization = "Bearer " + jwt.generateToken(user);
        projectId = UUID.fromString(postJson("/api/v1/projects", "{\"name\":\"Project\"}").path("id").asText());
    }

    /** Sends a JSON request and returns the public response data. */
    private JsonNode postJson(String path, String body) throws Exception {
        String response = mvc.perform(post(path).servletPath(path).header("Authorization", authorization)
                .contentType("application/json").content(body)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data");
    }

    /** Creates an uploading dataset through the supported interface. */
    private UUID dataset() throws Exception {
        return UUID.fromString(postJson("/api/v1/projects/" + projectId + "/datasets",
                "{\"name\":\"Photos\",\"files\":[{\"archivedName\":\"0001.jpg\","
                + "\"originalName\":\"photo.jpg\",\"contentType\":\"image/jpeg\",\"sizeBytes\":42}]}")
                .path("datasetId").asText());
    }

    @Test
    void oldProjectJobListIsNotAnEndpoint() throws Exception {
        String path = "/api/v1/projects/" + projectId + "/jobs";
        mvc.perform(get(path).servletPath(path).header("Authorization", authorization)).andExpect(status().isNotFound());
        assertThat(projects.existsById(projectId)).isTrue();
    }

    @Test
    void oldCompleteCannotQueueAnUploadingJob() throws Exception {
        UUID id = UUID.randomUUID();
        TrainingJob legacy = new TrainingJob();
        legacy.setId(id);
        legacy.setProjectId(projectId);
        legacy.setUserId(ownerId);
        legacy.setName("Old upload");
        legacy.setStatus(JobStatus.UPLOADING);
        jobs.saveAndFlush(legacy);
        String path = "/api/v1/projects/" + projectId + "/datasets/" + id + "/complete";
        mvc.perform(post(path).servletPath(path).header("Authorization", authorization)).andExpect(status().isNotFound());
        assertThat(jobs.findById(id).orElseThrow().getStatus()).isEqualTo(JobStatus.UPLOADING);
        verify(queue, never()).enqueue(any());
    }

    @Test
    void oldJobDeleteCannotRemoveAStoppedTrainingJob() throws Exception {
        UUID datasetId = dataset();
        postJson("/api/v1/datasets/" + datasetId + "/complete", "{}");
        UUID jobId = UUID.fromString(postJson("/api/v1/datasets/" + datasetId + "/training", "{}").path("id").asText());
        postJson("/api/v1/jobs/" + jobId + "/cancel", "{}");
        String path = "/api/v1/jobs/" + jobId;
        mvc.perform(delete(path).servletPath(path).header("Authorization", authorization)).andExpect(status().isNotFound());
        assertThat(datasets.existsById(datasetId)).isTrue();
        assertThat(jobs.existsById(jobId)).isTrue();
    }
}
