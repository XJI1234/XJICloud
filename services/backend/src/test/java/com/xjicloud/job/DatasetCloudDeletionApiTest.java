package com.xjicloud.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.DeletedObject;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;

/** Exercises deletion over HTTP against an in-memory database and fake S3 client. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:dataset-cloud-deletion;DB_CLOSE_DELAY=-1",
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
class DatasetCloudDeletionApiTest {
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
    private final NavigableSet<String> objects = new TreeSet<>();
    private final AtomicBoolean failDelete = new AtomicBoolean();
    private String authorization;
    private UUID projectId;

    /** Creates isolated S3 behavior and a project owned by a test user. */
    @BeforeEach
    void setUp() throws Exception {
        objects.clear();
        failDelete.set(false);
        S3Client s3 = mock(S3Client.class);
        when(s3.listObjectsV2(any(ListObjectsV2Request.class))).thenAnswer(call -> {
            ListObjectsV2Request request = call.getArgument(0);
            List<String> matches = objects.stream().filter(key -> key.startsWith(request.prefix()))
                    .filter(key -> request.continuationToken() == null || key.compareTo(request.continuationToken()) > 0)
                    .toList();
            int limit = Math.min(matches.size(), 1000);
            List<String> page = matches.subList(0, limit);
            boolean truncated = limit < matches.size();
            return ListObjectsV2Response.builder().contents(page.stream().map(key -> S3Object.builder().key(key).build()).toList())
                    .isTruncated(truncated).nextContinuationToken(truncated ? page.get(page.size() - 1) : null).build();
        });
        when(s3.deleteObjects(any(DeleteObjectsRequest.class))).thenAnswer(call -> {
            if (failDelete.getAndSet(false)) throw SdkClientException.create("simulated storage failure");
            assertThat(projects.existsById(projectId)).isTrue();
            DeleteObjectsRequest request = call.getArgument(0);
            assertThat(request.delete().objects()).hasSizeLessThanOrEqualTo(1000);
            List<DeletedObject> deleted = request.delete().objects().stream().map(item -> {
                objects.remove(item.key());
                return DeletedObject.builder().key(item.key()).build();
            }).toList();
            return DeleteObjectsResponse.builder().deleted(deleted).build();
        });
        ReflectionTestUtils.setField(oss, "s3Client", s3);
        UserAccount user = new UserAccount();
        user.setUsername("delete-" + UUID.randomUUID());
        user.setPasswordHash("test-only");
        user.setDisplayName("Delete test");
        user = users.saveAndFlush(user);
        authorization = "Bearer " + jwt.generateToken(user);
        projectId = UUID.fromString(postJson("/api/v1/projects", "{\"name\":\"Delete project\"}").path("id").asText());
    }

    /** Sends an authenticated JSON POST and returns its data. */
    private JsonNode postJson(String path, String body) throws Exception {
        String response = mvc.perform(post(path).servletPath(path).header("Authorization", authorization)
                .contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data");
    }

    /** Creates one dataset and puts representative objects into fake storage. */
    private UUID createDataset() throws Exception {
        UUID id = UUID.fromString(postJson("/api/v1/projects/" + projectId + "/datasets",
                "{\"name\":\"Photos\",\"files\":[{\"archivedName\":\"0001.jpg\","
                + "\"originalName\":\"photo.jpg\",\"contentType\":\"image/jpeg\",\"sizeBytes\":42}]}")
                .path("datasetId").asText());
        objects.add(prefix(id) + "images/0001.jpg");
        objects.add(prefix(id) + "manifest.json");
        return id;
    }

    /** Returns the dataset prefix in the confirmed storage layout. */
    private String prefix(UUID datasetId) {
        return "projects/" + projectId + "/datasets/" + datasetId + "/";
    }

    /** Deletes one HTTP resource and returns its status. */
    private int deletePath(String path) throws Exception {
        return mvc.perform(delete(path).servletPath(path).header("Authorization", authorization))
                .andReturn().getResponse().getStatus();
    }

    @ParameterizedTest
    @ValueSource(strings = {"UPLOADING", "READY"})
    void deletingDatasetRemovesOnlyItsExistingObjectsAndRecords(String state) throws Exception {
        UUID id = createDataset();
        UUID other = createDataset();
        if (state.equals("READY")) postJson("/api/v1/datasets/" + id + "/complete", "{}");
        IntStream.range(0, 1001).forEach(i -> objects.add(prefix(id) + "extra/" + String.format("%04d", i)));
        assertThat(deletePath("/api/v1/datasets/" + id)).isEqualTo(200);
        assertThat(objects).noneMatch(key -> key.startsWith(prefix(id)));
        assertThat(objects).anyMatch(key -> key.startsWith(prefix(other)));
        assertThat(datasets.existsById(id)).isFalse();
        assertThat(assets.findByDatasetIdOrderByFileNameAsc(id)).isEmpty();
        assertThat(datasets.existsById(other)).isTrue();
    }

    @Test
    void datasetStorageFailureKeepsRecordsAndCanBeRetried() throws Exception {
        UUID id = createDataset();
        postJson("/api/v1/datasets/" + id + "/complete", "{}");
        failDelete.set(true);
        assertThat(deletePath("/api/v1/datasets/" + id)).isBetween(400, 599);
        assertThat(failDelete).isFalse();
        assertThat(datasets.existsById(id)).isTrue();
        assertThat(assets.findByDatasetIdOrderByFileNameAsc(id)).hasSize(1);
        assertThat(deletePath("/api/v1/datasets/" + id)).isEqualTo(200);
        assertThat(datasets.existsById(id)).isFalse();
        assertThat(objects).noneMatch(key -> key.startsWith(prefix(id)));
    }

    @Test
    void projectDeletionCleansOnlyItsPrefixAndAllDatasetRecords() throws Exception {
        UUID first = createDataset();
        UUID second = createDataset();
        postJson("/api/v1/datasets/" + first + "/complete", "{}");
        String unrelated = "projects/other-project/datasets/other/manifest.json";
        objects.add(unrelated);
        assertThat(deletePath("/api/v1/projects/" + projectId)).isEqualTo(200);
        assertThat(projects.existsById(projectId)).isFalse();
        assertThat(datasets.existsById(first)).isFalse();
        assertThat(datasets.existsById(second)).isFalse();
        assertThat(assets.findByDatasetIdOrderByFileNameAsc(first)).isEmpty();
        assertThat(assets.findByDatasetIdOrderByFileNameAsc(second)).isEmpty();
        assertThat(objects).containsExactly(unrelated);
        verify(localFiles).deleteProjectDirectory(any(), any());
        verify(uploadSessions).deleteSessionsForProject(any(), any());
    }

    @Test
    void projectStorageFailurePreservesRecordsAndCanBeRetried() throws Exception {
        UUID id = createDataset();
        failDelete.set(true);
        assertThat(deletePath("/api/v1/projects/" + projectId)).isBetween(400, 599);
        assertThat(failDelete).isFalse();
        assertThat(projects.existsById(projectId)).isTrue();
        assertThat(datasets.existsById(id)).isTrue();
        assertThat(assets.findByDatasetIdOrderByFileNameAsc(id)).hasSize(1);
        assertThat(deletePath("/api/v1/projects/" + projectId)).isEqualTo(200);
        assertThat(projects.existsById(projectId)).isFalse();
        assertThat(objects).noneMatch(key -> key.startsWith(prefix(id)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"QUEUED", "RUNNING", "CANCELLATION_PENDING", "CLEANUP_PENDING"})
    void activeOrUnsettledTrainingBlocksBothDeletes(String state) throws Exception {
        UUID id = createDataset();
        postJson("/api/v1/datasets/" + id + "/complete", "{}");
        UUID jobId = UUID.fromString(postJson("/api/v1/datasets/" + id + "/training", "{}").path("id").asText());
        TrainingJob job = jobs.findById(jobId).orElseThrow();
        if (state.equals("RUNNING")) job.setStatus(JobStatus.RUNNING);
        if (state.endsWith("PENDING")) {
            job.setStatus(JobStatus.CANCELLED);
            job.setEciTaskId(UUID.randomUUID());
            job.setEciCleanupConfirmed(false);
            job.setEciCancellationPending(state.equals("CANCELLATION_PENDING"));
        }
        jobs.saveAndFlush(job);
        assertThat(deletePath("/api/v1/datasets/" + id)).isBetween(400, 499);
        assertThat(deletePath("/api/v1/projects/" + projectId)).isBetween(400, 499);
        assertThat(projects.existsById(projectId)).isTrue();
        assertThat(datasets.existsById(id)).isTrue();
        assertThat(jobs.existsById(jobId)).isTrue();
        assertThat(objects).anyMatch(key -> key.startsWith(prefix(id)));
    }
}
