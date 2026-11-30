package com.xjicloud.eci.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xjicloud.eci.provider.AutodlDeploymentProvider;
import com.xjicloud.eci.provider.FakeAutodlDeploymentApi;
import java.io.IOException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * AutoDL 运行时地址热更新验收：保存后同一 8081 进程的 provider 和已保存 Token 测通立即使用新地址。
 */
@SpringBootTest(properties = {
        "eci.mock=true",
        "eci.api-key=test-api-key",
        "eci.console.open-browser=false",
        "spring.datasource.url=jdbc:h2:mem:eci-autodl-runtime-connection;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class AutodlRuntimeConnectionApiTest {

    private static final String API_KEY = "test-api-key";
    private static final String RUNTIME_CONFIG = "/api/v1/eci/runtime-config";
    private static final String RUNTIME_CREDENTIALS = "/api/v1/eci/runtime-credentials";
    private static final String TOKEN = "autodl-runtime-token-1234";
    private static final FakeAutodlDeploymentApi INITIAL = startFake();
    private static final FakeAutodlDeploymentApi UPDATED = startFake();

    @DynamicPropertySource
    static void autodlInitialAddress(DynamicPropertyRegistry registry) {
        registry.add("eci.autodl.base-url", INITIAL::baseUrl);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AutodlDeploymentProvider provider;

    @Autowired
    private ObjectMapper objectMapper;

    /** 每个测试把运行时地址恢复为启动地址，并保存当前 AutoDL Token。 */
    @BeforeEach
    void resetRuntimeAddressAndToken() throws Exception {
        putConnection(INITIAL.baseUrl());
        mockMvc.perform(put(RUNTIME_CREDENTIALS)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\",\"token\":\"" + TOKEN + "\"}"))
                .andExpect(status().isOk());
    }

    /** 保存新地址后，下一次 provider 调用必须直接访问新主机。 */
    @Test
    void savedAddressIsUsedByNextProviderCall() {
        int initialCalls = INITIAL.requests("POST", AutodlDeploymentProvider.LIST_PATH).size();
        int updatedCalls = UPDATED.requests("POST", AutodlDeploymentProvider.LIST_PATH).size();

        putConnection(UPDATED.baseUrl());
        provider.describe("autodl-missing-after-address-change");

        assertThat(INITIAL.requests("POST", AutodlDeploymentProvider.LIST_PATH))
                .as("旧地址不应再收到 provider 列表请求")
                .hasSize(initialCalls);
        assertThat(UPDATED.requests("POST", AutodlDeploymentProvider.LIST_PATH))
                .as("新地址应立即收到 provider 列表请求")
                .hasSize(updatedCalls + 1)
                .last()
                .extracting(FakeAutodlDeploymentApi.Request::authorization)
                .isEqualTo(TOKEN);
    }

    /** 保存新地址后，已保存 Token 测通必须直接访问新主机。 */
    @Test
    void savedAddressIsUsedByNextSavedTokenProbe() throws Exception {
        int updatedCalls = UPDATED.requests("POST", AutodlDeploymentProvider.LIST_PATH).size();

        putConnection(UPDATED.baseUrl());
        mockMvc.perform(post(RUNTIME_CREDENTIALS + "/test")
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true));

        assertThat(UPDATED.requests("POST", AutodlDeploymentProvider.LIST_PATH))
                .hasSize(updatedCalls + 1)
                .last()
                .extracting(FakeAutodlDeploymentApi.Request::authorization)
                .isEqualTo(TOKEN);
    }

    /** AutoDL 地址拒绝 HttpClient 不支持的协议。 */
    @Test
    void rejectsFtpAddress() throws Exception {
        mockMvc.perform(put(RUNTIME_CONFIG + "/autodl")
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ECI_AUTODL_BASE_URL\":\"ftp://example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    /** AutoDL 地址接受 HttpClient 支持的 HTTP(S) 协议。 */
    @Test
    void acceptsHttpAndHttpsAddresses() {
        putConnection("http://example.com");
        putConnection("https://example.com");
    }

    /** 保存 AutoDL 地址并确认响应中的 source/value 来自数据库覆盖值。 */
    private void putConnection(String address) {
        try {
            MvcResult result = mockMvc.perform(put(RUNTIME_CONFIG + "/autodl")
                            .header("X-Api-Key", API_KEY)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"ECI_AUTODL_BASE_URL\":\"" + address + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andReturn();

            JsonNode field = findField(
                    objectMapper.readTree(result.getResponse().getContentAsString()),
                    "ECI_AUTODL_BASE_URL"
            );
            assertThat(field.path("value").asText()).isEqualTo(address);
            assertThat(field.path("source").asText()).isEqualTo("database");
        } catch (Exception ex) {
            throw new AssertionError("保存 AutoDL 连接失败", ex);
        }
    }

    /** 在 runtime-config 响应中按 key 查找字段。 */
    private JsonNode findField(JsonNode response, String key) {
        JsonNode fields = response.path("data").path("autodl").path("fields");
        for (JsonNode field : fields) {
            if (key.equals(field.path("key").asText())) {
                return field;
            }
        }
        throw new AssertionError("runtime-config 响应缺少 " + key + ": " + response);
    }

    /** 启动本机假 AutoDL 服务。 */
    private static FakeAutodlDeploymentApi startFake() {
        try {
            return FakeAutodlDeploymentApi.start();
        } catch (IOException ex) {
            throw new IllegalStateException("无法启动假 AutoDL 服务", ex);
        }
    }

    /** 关闭两台假 AutoDL 服务。 */
    @AfterAll
    static void closeFakes() {
        INITIAL.close();
        UPDATED.close();
    }
}
