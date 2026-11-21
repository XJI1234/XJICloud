package com.xjicloud.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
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
import com.xjicloud.model.LocalFileStoreService;
import com.xjicloud.model.ModelUploadSessionService;
import com.xjicloud.oss.OssStorageService;
import com.xjicloud.project.ProjectRepository;
import com.xjicloud.queue.RedisQueueService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;

/** Verifies that active training blocks project deletion with isolated storage. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:project-dataset-guard;DB_CLOSE_DELAY=-1",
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
class ProjectDatasetDeleteGuardTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserAccountRepository users;
    @Autowired ProjectRepository projects;
    @Autowired DatasetRepository datasets;
    @Autowired DatasetAssetRepository assets;
    @Autowired TrainingJobRepository jobs;
    @Autowired JwtService jwt;
    @Autowired OssStorageService oss;
    @MockBean RedisQueueService queue;
    @MockBean EciManagerClient eci;
    @MockBean LocalFileStoreService localFiles;
    @MockBean ModelUploadSessionService uploadSessions;
    private String authorization;
    private UUID projectId;
    private S3Client s3;

    /** Creates a test user and project in the in-memory database. */
    @BeforeEach
    void setUp() throws Exception {
        s3 = mock(S3Client.class);
        ReflectionTestUtils.setField(oss, "s3Client", s3);
        UserAccount user = new UserAccount();
        user.setUsername("guard-" + UUID.randomUUID());
        user.setPasswordHash("test-only");
        user.setDisplayName("Guard test");
        user = users.saveAndFlush(user);
        authorization = "Bearer " + jwt.generateToken(user);
        projectId = UUID.fromString(postJson("/api/v1/projects", "{\"name\":\"Guard project\"}").path("id").asText());
    }

    /** Sends an authenticated JSON request and returns the response data. */
    private JsonNode postJson(String path, String body) throws Exception {
        String response = mvc.perform(post(path).servletPath(path).header("Authorization", authorization)
                .contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data");
    }

    @ParameterizedTest
    @ValueSource(strings = {"QUEUED"})
    void projectWithDatasetCannotBeDeletedAndRetainsItsRecords(String state) throws Exception {
        UUID datasetId = UUID.fromString(postJson("/api/v1/projects/" + projectId + "/datasets",
                "{\"name\":\"Photos\",\"files\":[{\"archivedName\":\"0001.jpg\","
                + "\"originalName\":\"photo.jpg\",\"contentType\":\"image/jpeg\",\"sizeBytes\":42}]}")
                .path("datasetId").asText());
        UUID jobId = null;
        if (!state.equals("UPLOADING")) {
            postJson("/api/v1/datasets/" + datasetId + "/complete", "{}");
        }
        if (state.equals("QUEUED")) {
            jobId = UUID.fromString(postJson("/api/v1/datasets/" + datasetId + "/training", "{}").path("id").asText());
        }
        assertThat(datasets.existsById(datasetId)).isTrue();
        assertThat(assets.findByDatasetIdOrderByFileNameAsc(datasetId)).hasSize(1);
        String path = "/api/v1/projects/" + projectId;
        mvc.perform(delete(path).servletPath(path).header("Authorization", authorization))
                .andExpect(status().is4xxClientError());
        verify(s3, never()).listObjectsV2(any(ListObjectsV2Request.class));
        assertThat(projects.existsById(projectId)).isTrue();
        assertThat(datasets.existsById(datasetId)).isTrue();
        assertThat(assets.findByDatasetIdOrderByFileNameAsc(datasetId)).hasSize(1);
        if (jobId != null) assertThat(jobs.existsById(jobId)).isTrue();
        mvc.perform(get("/api/v1/projects/" + projectId + "/datasets")
                .servletPath("/api/v1/projects/" + projectId + "/datasets").header("Authorization", authorization))
                .andExpect(status().isOk());
    }

    @Test
    void projectWithoutDatasetsCanStillBeDeleted() throws Exception {
        String path = "/api/v1/projects/" + projectId;
        String objectKey = "projects/" + projectId + "/orphan.bin";
        when(s3.listObjectsV2(any(ListObjectsV2Request.class))).thenReturn(ListObjectsV2Response.builder()
                .contents(S3Object.builder().key(objectKey).build()).isTruncated(false).build());
        when(s3.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(DeleteObjectsResponse.builder().build());
        mvc.perform(delete(path).servletPath(path).header("Authorization", authorization)).andExpect(status().isOk());
        assertThat(projects.existsById(projectId)).isFalse();
        ArgumentCaptor<ListObjectsV2Request> listing = ArgumentCaptor.forClass(ListObjectsV2Request.class);
        verify(s3).listObjectsV2(listing.capture());
        assertThat(listing.getValue().prefix()).isEqualTo("projects/" + projectId + "/");
        ArgumentCaptor<DeleteObjectsRequest> deletion = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(s3).deleteObjects(deletion.capture());
        assertThat(deletion.getValue().delete().objects()).extracting(item -> item.key()).containsExactly(objectKey);
    }
}
