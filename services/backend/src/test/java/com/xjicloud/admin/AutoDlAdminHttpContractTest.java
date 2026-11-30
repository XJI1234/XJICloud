package com.xjicloud.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.xjicloud.queue.RedisQueueService;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 8080 AutoDL 管理边界验收：401/403、连接热保存、Token 持久化 CRUD、脱敏与当前项保护。
 * 8081 使用本机假服务，CI 不连真云或真实 eci-manager。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:autodl-admin-http;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "xjicloud.eci-manager.scheduler-enabled=false",
        "xjicloud.admin.default-password=test-only-admin-password",
        "xjicloud.oss.endpoint=http://127.0.0.1:19000",
        "xjicloud.oss.region=us-east-1",
        "xjicloud.oss.bucket=autodl-admin-test",
        "xjicloud.oss.access-key=test-only",
        "xjicloud.oss.secret-key=test-only"
})
@AutoConfigureMockMvc
@Import(CloudAccessKeyControllerAuthTest.TestSecurityConfig.class)
class AutoDlAdminHttpContractTest {

    private static final String CONNECTION_PATH = "/api/v1/admin/autodl/connection";
    private static final String TOKENS_PATH = "/api/v1/admin/autodl/tokens";
    private static final FakeEciManagerServer ECI_MANAGER = startEciManager();

    @DynamicPropertySource
    static void eciManagerProperties(DynamicPropertyRegistry registry) {
        registry.add("xjicloud.eci-manager.base-url", ECI_MANAGER::baseUrl);
        registry.add("xjicloud.eci-manager.api-key", () -> FakeEciManagerServer.API_KEY);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private RedisQueueService redisQueueService;

    /** 每个测试恢复假 8081 的初始连接地址，避免测试间状态泄漏。 */
    @BeforeEach
    void resetFakeEciManager() {
        ECI_MANAGER.reset();
    }

    /** 未登录访问连接和 Token 边界都必须返回 401。 */
    @Test
    void unauthenticatedRequestsReturn401() throws Exception {
        mockMvc.perform(get(CONNECTION_PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(TOKENS_PATH)).andExpect(status().isUnauthorized());
    }

    /** 普通用户访问 AutoDL 管理边界必须返回 403。 */
    @Test
    @WithMockUser(roles = "USER")
    void nonAdminRequestsReturn403() throws Exception {
        mockMvc.perform(put(CONNECTION_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"baseUrl\":\"https://autodl.example.test\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(TOKENS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"blocked\",\"token\":\"blocked-token-1234\"}"))
                .andExpect(status().isForbidden());
    }

    /** 保存连接地址后，下一次读取和 8081 运行时配置都必须立即看到新地址。 */
    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanSaveAndReadAutodlConnectionWithoutRestart() throws Exception {
        String address = "https://autodl-private.example.test";

        mockMvc.perform(put(CONNECTION_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"baseUrl\":\"" + address + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.baseUrl").value(address));

        mockMvc.perform(get(CONNECTION_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.baseUrl").value(address));

        assertThat(ECI_MANAGER.baseUrlValue()).isEqualTo(address);
    }

    /** Token 新增、改名、选用、测通、删除及列表字段必须符合管理契约。 */
    @Test
    @WithMockUser(roles = "ADMIN")
    void tokenLifecyclePersistsMasksAndProtectsCurrentToken() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String firstName = "autodl-primary-" + suffix;
        String renamed = "autodl-primary-renamed-" + suffix;
        String secondName = "autodl-spare-" + suffix;
        String firstToken = "autodl-token-primary-" + suffix + "-1234";
        String secondToken = "autodl-token-spare-" + suffix + "-5678";

        JsonNode first = createToken(firstName, firstToken);
        JsonNode second = createToken(secondName, secondToken);
        String firstId = first.path("id").asText();
        String secondId = second.path("id").asText();
        assertThat(firstId).isNotBlank();
        assertThat(secondId).isNotBlank();

        MvcResult renameResult = mockMvc.perform(put(TOKENS_PATH + "/" + firstId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + renamed + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(renamed))
                .andReturn();
        assertThat(renameResult.getResponse().getContentAsString()).doesNotContain(firstToken);

        MvcResult selectResult = mockMvc.perform(post(TOKENS_PATH + "/" + firstId + "/select"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current").value(true))
                .andReturn();
        assertThat(selectResult.getResponse().getContentAsString()).doesNotContain(firstToken);
        assertThat(ECI_MANAGER.lastSelectedToken()).isEqualTo(firstToken);

        MvcResult listResult = mockMvc.perform(get(TOKENS_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.currentId").value(firstId))
                .andReturn();
        JsonNode listed = findItem(listResult, firstId);
        List<String> listedFields = new ArrayList<>();
        listed.fieldNames().forEachRemaining(listedFields::add);
        assertThat(listedFields).containsExactlyInAnyOrderElementsOf(
                Set.of("id", "name", "tokenHint", "current", "updatedAt")
        );
        assertThat(listed.path("name").asText()).isEqualTo(renamed);
        assertThat(listed.path("tokenHint").asText()).contains("****").isNotEqualTo(firstToken);
        assertThat(listed.path("current").asBoolean()).isTrue();
        assertThat(listResult.getResponse().getContentAsString())
                .doesNotContain(firstToken)
                .doesNotContain(secondToken);

        MvcResult testResult = mockMvc.perform(post(TOKENS_PATH + "/" + firstId + "/test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true))
                .andReturn();
        assertThat(testResult.getResponse().getContentAsString()).doesNotContain(firstToken);
        assertThat(ECI_MANAGER.lastTestedToken()).isEqualTo(firstToken);

        mockMvc.perform(delete(TOKENS_PATH + "/" + firstId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(delete(TOKENS_PATH + "/" + secondId))
                .andExpect(status().isOk());

        MvcResult afterDelete = mockMvc.perform(get(TOKENS_PATH))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(itemById(afterDelete, secondId)).isNull();
    }

    /** 显式契约：TrainingJob 不新增 AutoDL Token 快照列。 */
    @Test
    void trainingJobsDoNotPersistAutodlTokenSnapshot() {
        List<String> columns = jdbcTemplate.queryForList(
                "select column_name from information_schema.columns where table_name = 'TRAINING_JOBS'",
                String.class
        );
        assertThat(columns)
                .as("TrainingJob 只能引用当前 AutoDL Token，不得保存 Token 快照")
                .noneMatch(column -> {
                    String normalized = column.toLowerCase();
                    return normalized.contains("autodl") && normalized.contains("token");
                });
    }

    /** 通过 admin API 新增 Token 并返回脱敏记录。 */
    private JsonNode createToken(String name, String token) throws Exception {
        MvcResult result = mockMvc.perform(post(TOKENS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.name").value(name))
                .andExpect(jsonPath("$.data.tokenHint").value(org.hamcrest.Matchers.containsString("****")))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain(token);
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    /** 在列表响应中按 ID 查找 Token 项。 */
    private JsonNode findItem(MvcResult result, String id) throws Exception {
        JsonNode item = itemById(result, id);
        assertThat(item).as("Token %s 应出现在列表", id).isNotNull();
        return item;
    }

    /** 在列表响应中按 ID 查找 Token 项，不存在时返回 null。 */
    private JsonNode itemById(MvcResult result, String id) throws Exception {
        JsonNode items = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("items");
        for (JsonNode item : items) {
            if (id.equals(item.path("id").asText())) {
                return item;
            }
        }
        return null;
    }

    /** 启动本机假 8081，供 8080 真实 HTTP 客户端调用。 */
    private static FakeEciManagerServer startEciManager() {
        try {
            return FakeEciManagerServer.start();
        } catch (IOException ex) {
            throw new IllegalStateException("无法启动假 eci-manager", ex);
        }
    }

    /** 关闭类级假 8081 服务。 */
    @AfterAll
    static void closeEciManager() {
        ECI_MANAGER.close();
    }

    /** 测试专用 eci-manager：保存 AutoDL 运行时地址并记录当前 Token 请求。 */
    private static final class FakeEciManagerServer implements AutoCloseable {

        private static final String API_KEY = "test-eci-api-key";
        private static final String INITIAL_ADDRESS = "https://autodl-initial.example.test";

        private final HttpServer server;
        private final ObjectMapper mapper = new ObjectMapper();
        private final AtomicReference<String> baseUrl = new AtomicReference<>(INITIAL_ADDRESS);
        private volatile String lastSelectedToken = "";
        private volatile String lastTestedToken = "";

        /** 包装已绑定随机端口的 HTTP 服务。 */
        private FakeEciManagerServer(HttpServer server) {
            this.server = server;
        }

        /** 启动随机端口的本机 HTTP 服务。 */
        private static FakeEciManagerServer start() throws IOException {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            FakeEciManagerServer fake = new FakeEciManagerServer(server);
            server.createContext("/", fake::handle);
            server.start();
            return fake;
        }

        /** 返回 8080 测试上下文使用的假 eci-manager 地址。 */
        private String baseUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        /** 返回当前假 8081 保存的 AutoDL 连接地址。 */
        private String baseUrlValue() {
            return baseUrl.get();
        }

        /** 返回最近一次选用 Token 请求中的完整 Token，仅供断言 8080 确实热更新。 */
        private String lastSelectedToken() {
            return lastSelectedToken;
        }

        /** 返回最近一次已保存 Token 测通请求中的完整 Token，仅供断言测通使用已保存值。 */
        private String lastTestedToken() {
            return lastTestedToken;
        }

        /** 恢复测试初始状态。 */
        private void reset() {
            baseUrl.set(INITIAL_ADDRESS);
            lastSelectedToken = "";
            lastTestedToken = "";
        }

        /** 路由测试用 8081 API。 */
        private void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if ("GET".equals(method) && "/api/v1/eci/runtime-config".equals(path)) {
                write(exchange, 200, configResponse());
                return;
            }
            if ("PUT".equals(method) && "/api/v1/eci/runtime-config/autodl".equals(path)) {
                JsonNode json = mapper.readTree(body);
                baseUrl.set(json.path("ECI_AUTODL_BASE_URL").asText());
                write(exchange, 200, configResponse());
                return;
            }
            if ("PUT".equals(method) && "/api/v1/eci/runtime-credentials".equals(path)) {
                JsonNode json = mapper.readTree(body);
                lastSelectedToken = json.path("token").asText();
                write(exchange, 200, "{\"success\":true,\"message\":null,\"data\":{}}");
                return;
            }
            if ("POST".equals(method) && "/api/v1/eci/runtime-credentials/test".equals(path)) {
                JsonNode json = mapper.readTree(body);
                lastTestedToken = json.path("token").asText();
                write(exchange, 200,
                        "{\"success\":true,\"message\":null,\"data\":{\"resource\":\"AUTODL\","
                                + "\"ok\":true,\"accessKeyHint\":\"****\",\"detail\":\"\"}}");
                return;
            }
            write(exchange, 404, "{\"success\":false,\"message\":\"not found\",\"data\":null}");
        }

        /** 返回包含 AutoDL 地址字段的 runtime-config 响应。 */
        private String configResponse() {
            return """
                    {"success":true,"message":null,"data":{
                      "network":{"id":"network","label":"网络","fields":[]},
                      "oss":{"id":"oss","label":"OSS","fields":[]},
                      "advanced":{"id":"advanced","label":"高级","fields":[]},
                      "autodl":{"id":"autodl","label":"AutoDL","fields":[
                        {"key":"ECI_AUTODL_BASE_URL","displayName":"API 地址","groupLabel":"",
                         "value":"%s","source":"database","allowEmpty":true,
                         "valueType":"URL","validationRule":"须为带协议和主机名的 URL"}
                      ]}
                    }}
                    """.formatted(baseUrl.get());
        }

        /** 写出 JSON 响应并关闭请求。 */
        private void write(HttpExchange exchange, int status, String body) throws IOException {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        }

        /** 关闭本机假服务。 */
        @Override
        public void close() {
            server.stop(0);
        }
    }
}
