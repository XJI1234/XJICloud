package com.xjicloud.eci.lifecycle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.eci.provider.AutodlDeploymentProvider;
import com.xjicloud.eci.provider.FakeAutodlDeploymentApi;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * provider=AUTODL 的任务生命周期：提交 → Running → 取消 → 清理确认；Token 热切与清理失败可见。
 * AutoDL 只连本机假服务，ECI 走 Mock；CI 不连真云。
 */
@SpringBootTest(properties = {
        "eci.mock=true",
        "eci.api-key=test-api-key",
        "eci.mock-auto-complete-sec=0",
        "eci.task-poll-interval-sec=1",
        "eci.poll-interval-ms=50",
        "eci.lifecycle-action.dispatch-interval-ms=50",
        "eci.lifecycle-action.retry-initial-sec=1",
        "eci.lifecycle-action.retry-max-sec=1",
        "spring.datasource.url=jdbc:h2:mem:eci-autodl-lifecycle;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class AutodlLifecycleApiTest {

    private static final String TASKS = "/api/v1/eci/tasks";
    private static final String CREDS = "/api/v1/eci/runtime-credentials";
    private static final String API_KEY = "test-api-key";
    private static final String TOKEN = "autodl-token-1";

    private static final FakeAutodlDeploymentApi AUTODL = startFake();

    private static FakeAutodlDeploymentApi startFake() {
        try {
            return FakeAutodlDeploymentApi.start();
        } catch (IOException ex) {
            throw new IllegalStateException("无法启动假 AutoDL 服务", ex);
        }
    }

    @DynamicPropertySource
    static void autodlBaseUrl(DynamicPropertyRegistry registry) {
        registry.add("eci.autodl.base-url", AUTODL::baseUrl);
    }

    @AfterAll
    static void stopFake() {
        AUTODL.close();
    }

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void autodlTaskRunsThenCancelCleansUpAndConfirms() throws Exception {
        putToken(TOKEN);

        UUID taskId = createAutodlTask("autodl-run-1");
        awaitStatus(taskId, "RUNNING", Duration.ofSeconds(20));

        JsonNode running = getTask(taskId);
        assertThat(running.path("cloudStatus").asText()).isEqualTo("Running");
        assertThat(running.path("cleanupConfirmed").asBoolean()).isFalse();
        assertThat(AUTODL.requests("POST", AutodlDeploymentProvider.CREATE_PATH))
                .anySatisfy(request -> {
                    assertThat(request.authorization()).isEqualTo(TOKEN);
                    assertThat(request.body().path("container_template").path("image_uuid").asText())
                            .isEqualTo("image-db8346e037");
                });

        mockMvc.perform(post(TASKS + "/" + taskId + "/cancel").header("X-Api-Key", API_KEY))
                .andExpect(status().isOk());

        awaitStatus(taskId, "CANCELLED", Duration.ofSeconds(20));
        JsonNode cancelled = getTask(taskId);
        assertThat(cancelled.path("cleanupConfirmed").asBoolean()).isTrue();
        assertThat(AUTODL.requests("PUT", AutodlDeploymentProvider.STOP_PATH)).isNotEmpty();
        assertThat(AUTODL.requests("DELETE", AutodlDeploymentProvider.CREATE_PATH)).isNotEmpty();
    }

    @Test
    void replacedTokenIsUsedForQueryAndCleanup() throws Exception {
        putToken(TOKEN);
        UUID first = createAutodlTask("autodl-swap-1");
        awaitStatus(first, "RUNNING", Duration.ofSeconds(20));

        String next = "autodl-token-2";
        putToken(next);
        int listCallsBefore = AUTODL.requests("POST", AutodlDeploymentProvider.LIST_PATH).size();

        mockMvc.perform(post(TASKS + "/" + first + "/cancel").header("X-Api-Key", API_KEY))
                .andExpect(status().isOk());
        awaitStatus(first, "CANCELLED", Duration.ofSeconds(20));

        List<FakeAutodlDeploymentApi.Request> afterSwap = AUTODL
                .requests("POST", AutodlDeploymentProvider.LIST_PATH)
                .subList(listCallsBefore, AUTODL.requests("POST", AutodlDeploymentProvider.LIST_PATH).size());
        assertThat(afterSwap).isNotEmpty();
        assertThat(afterSwap).allSatisfy(request ->
                assertThat(request.authorization()).isEqualTo(next));
        assertThat(AUTODL.requests("DELETE", AutodlDeploymentProvider.CREATE_PATH))
                .anySatisfy(request -> assertThat(request.authorization()).isEqualTo(next));
    }

    @Test
    void cleanupFailureStaysUnconfirmedThenConvergesAfterRetry() throws Exception {
        putToken(TOKEN);
        UUID taskId = createAutodlTask("autodl-cleanup-fail-1");
        awaitStatus(taskId, "RUNNING", Duration.ofSeconds(20));

        AUTODL.failDeleteWith(500);
        mockMvc.perform(post(TASKS + "/" + taskId + "/cancel").header("X-Api-Key", API_KEY))
                .andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            JsonNode task = getTask(taskId);
            assertThat(task.path("status").asText()).isEqualTo("CANCELLING");
            assertThat(task.path("cleanupConfirmed").asBoolean()).isFalse();
            assertThat(task.path("statusReason").asText()).contains("500");
        });

        AUTODL.failDeleteWith(0);
        awaitStatus(taskId, "CANCELLED", Duration.ofSeconds(30));
        assertThat(getTask(taskId).path("cleanupConfirmed").asBoolean()).isTrue();
    }

    @Test
    void revokedTokenKeepsCleanupPendingAndRecoversAfterReauthorization() throws Exception {
        putToken(TOKEN);
        UUID taskId = createAutodlTask("autodl-revoked-1");
        awaitStatus(taskId, "RUNNING", Duration.ofSeconds(20));

        AUTODL.setTokenAuthorized(false);
        mockMvc.perform(post(TASKS + "/" + taskId + "/cancel").header("X-Api-Key", API_KEY))
                .andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            JsonNode task = getTask(taskId);
            assertThat(task.path("status").asText()).isEqualTo("CANCELLING");
            assertThat(task.path("cleanupConfirmed").asBoolean()).isFalse();
            assertThat(task.path("statusReason").asText()).contains("Token 无效或权限不足");
        });

        AUTODL.setTokenAuthorized(true);
        awaitStatus(taskId, "CANCELLED", Duration.ofSeconds(30));
        assertThat(getTask(taskId).path("cleanupConfirmed").asBoolean()).isTrue();
        assertThat(AUTODL.requests("DELETE", AutodlDeploymentProvider.CREATE_PATH)).isNotEmpty();
    }

    @Test
    void aliyunTaskKeepsWorkingWithoutProviderField() throws Exception {
        String body = "{\"name\":\"eci-default-1\",\"image\":\"nginx:alpine\",\"command\":[\"/bin/sh\"]}";
        String response = mockMvc.perform(post(TASKS)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        UUID taskId = UUID.fromString(mapper.readTree(response).path("data").path("id").asText());

        awaitStatus(taskId, "RUNNING", Duration.ofSeconds(20));
        mockMvc.perform(post(TASKS + "/" + taskId + "/cancel").header("X-Api-Key", API_KEY))
                .andExpect(status().isOk());
        awaitStatus(taskId, "CANCELLED", Duration.ofSeconds(20));
        assertThat(getTask(taskId).path("cleanupConfirmed").asBoolean()).isTrue();
    }

    private void putToken(String token) throws Exception {
        mockMvc.perform(put(CREDS)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\",\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resources.AUTODL.configured").value(true));
    }

    private UUID createAutodlTask(String name) throws Exception {
        String body = """
                {
                  "name": "%s",
                  "provider": "AUTODL",
                  "image": "image-db8346e037",
                  "command": ["/opt/3dgs/docker/entrypoint.sh"],
                  "args": ["shell", "python3 -c 'print(1)'"],
                  "env": {"ROOT_DIR": "/data"},
                  "maxRuntimeSec": 300,
                  "autodl": {
                    "imageUuid": "image-db8346e037",
                    "gpuNameSet": ["RTX 4090"],
                    "cudaVersion": 118,
                    "gpuCount": 1,
                    "cpuNumFrom": 4,
                    "cpuNumTo": 16,
                    "memorySizeFromGiB": 16,
                    "memorySizeToGiB": 64,
                    "priceFromMilli": 100,
                    "priceToMilli": 9000,
                    "deploymentType": "Container",
                    "reuseContainer": true
                  }
                }
                """.formatted(name);
        String response = mockMvc.perform(post(TASKS)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return UUID.fromString(mapper.readTree(response).path("data").path("id").asText());
    }

    private JsonNode getTask(UUID taskId) throws Exception {
        String body = mockMvc.perform(get(TASKS + "/" + taskId).header("X-Api-Key", API_KEY))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return mapper.readTree(body).path("data");
    }

    private void awaitStatus(UUID taskId, String expected, Duration timeout) {
        await().atMost(timeout).untilAsserted(() ->
                assertThat(getTask(taskId).path("status").asText()).isEqualTo(expected));
    }
}
