package com.xjicloud.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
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
import com.xjicloud.config.SystemConfigRepository;
import com.xjicloud.queue.RedisQueueService;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 8080 AutoDL 管理边界验收：401/403、连接保存、Token CRUD、Task Defaults 与诊断脱敏。
 * 8081 使用本机假服务，CI 不连真云或真实 eci-manager。
 */
@ActiveProfiles("autodl-task-defaults")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:autodl-admin-http;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "xjicloud.eci-manager.scheduler-enabled=false",
        "xjicloud.admin.default-password=test-only-admin-password",
        "xjicloud.oss.endpoint=http://127.0.0.1:19000",
        "xjicloud.oss.region=us-east-1",
        "xjicloud.oss.bucket=autodl-admin-test",
        "xjicloud.oss.access-key=test-only",
        "xjicloud.oss.secret-key=oss-secret-must-not-leak"
})
@AutoConfigureMockMvc
@Import(CloudAccessKeyControllerAuthTest.TestSecurityConfig.class)
class AutoDlAdminHttpContractTest {

    private static final String CONNECTION_PATH = "/api/v1/admin/autodl/connection";
    private static final String TOKENS_PATH = "/api/v1/admin/autodl/tokens";
    private static final String TASK_DEFAULTS_PATH = "/api/v1/admin/autodl/task-defaults";
    private static final String DIAGNOSTICS_PATH = "/api/v1/admin/autodl/diagnostics";
    private static final String TASK_DEFAULTS_DB_KEY = "training.clouds.autodl.image-uuid";
    private static final String OSS_SECRET = "oss-secret-must-not-leak";
    private static final String RAW_CLOUD_RESPONSE = "raw-autodl-response-must-not-leak";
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

    @SpyBean
    private AutoDlTaskDefaultsService taskDefaultsService;

    /** 每个测试恢复假 8081 和数据库覆盖值，避免测试间状态泄漏。 */
    @BeforeEach
    void resetFakeEciManager() {
        ECI_MANAGER.reset();
        jdbcTemplate.update("delete from system_config where config_key = ?", TASK_DEFAULTS_DB_KEY);
    }

    /** 未登录访问全部 AutoDL 管理边界都必须返回 401。 */
    @Test
    void unauthenticatedRequestsReturn401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/training-settings")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(CONNECTION_PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(TOKENS_PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(TASK_DEFAULTS_PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(DIAGNOSTICS_PATH)).andExpect(status().isUnauthorized());
    }

    /** 普通用户访问全部 AutoDL 管理边界必须返回 403。 */
    @Test
    @WithMockUser(roles = "USER")
    void nonAdminRequestsReturn403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/training-settings")).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/admin/training-settings").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(CONNECTION_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"baseUrl\":\"https://autodl.example.test\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(TOKENS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"blocked\",\"token\":\"blocked-token-1234\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(TASK_DEFAULTS_PATH)).andExpect(status().isForbidden());
        mockMvc.perform(get(DIAGNOSTICS_PATH)).andExpect(status().isForbidden());
    }

    /** Task Defaults 同时展示有效、非法、显式空值、来源和价格原始值/展示值。 */
    @Test
    @WithMockUser(roles = "ADMIN")
    void taskDefaultsExposeFieldStatusSourcesAndPriceConversion() throws Exception {
        jdbcTemplate.update(
                "insert into system_config (config_key, config_value, updated_at) values (?, ?, current_timestamp)",
                TASK_DEFAULTS_DB_KEY,
                "image-db-001"
        );

        MvcResult result = mockMvc.perform(get(TASK_DEFAULTS_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();

        JsonNode fields = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("fields");
        assertThat(fieldKeys(fields)).containsExactlyInAnyOrder(
                "imageUuid",
                "gpuNameSet",
                "gpuCount",
                "cudaVersion",
                "cpuNumRange",
                "memorySizeRange",
                "priceRange",
                "maxRuntimeSeconds"
        );

        assertField(fieldByKey(fields, "imageUuid"), "valid", "configuration-file", "config-file-image");
        assertField(fieldByKey(fields, "gpuNameSet"), "valid", "configuration-file", "Config File GPU");
        assertField(fieldByKey(fields, "gpuCount"), "valid", "configuration-file", "1");
        assertField(fieldByKey(fields, "cudaVersion"), "valid", "configuration-file", "118");

        JsonNode cpuRange = fieldByKey(fields, "cpuNumRange");
        assertThat(cpuRange.path("status").asText()).isEqualTo("invalid");
        assertThat(cpuRange.path("source").asText()).isEqualTo("configuration-file");
        assertThat(cpuRange.path("value").path("from").asInt()).isEqualTo(16);
        assertThat(cpuRange.path("value").path("to").asInt()).isEqualTo(4);
        assertThat(cpuRange.path("reason").asText()).isNotBlank();

        JsonNode memoryRange = fieldByKey(fields, "memorySizeRange");
        assertThat(memoryRange.path("status").asText()).isEqualTo("valid");
        assertThat(memoryRange.path("source").asText()).isEqualTo("configuration-file");
        assertThat(memoryRange.path("value").path("from").asInt()).isEqualTo(16);
        assertThat(memoryRange.path("value").path("to").asInt()).isEqualTo(64);

        JsonNode priceRange = fieldByKey(fields, "priceRange");
        assertThat(priceRange.path("status").asText()).isEqualTo("valid");
        assertThat(priceRange.path("source").asText()).isEqualTo("configuration-file");
        assertThat(priceRange.path("value").path("fromMilli").asInt()).isEqualTo(100);
        assertThat(priceRange.path("value").path("toMilli").asInt()).isEqualTo(9000);
        assertThat(priceRange.path("displayValue").path("fromYuanPerHour").asDouble()).isEqualTo(0.1);
        assertThat(priceRange.path("displayValue").path("toYuanPerHour").asDouble()).isEqualTo(9.0);
        assertThat(priceRange.path("displayValue").path("unit").asText()).isEqualTo("元/小时");

        JsonNode maxRuntime = fieldByKey(fields, "maxRuntimeSeconds");
        assertThat(maxRuntime.has("value")).isTrue();
        assertThat(maxRuntime.path("status").asText()).isEqualTo("missing");
        assertThat(maxRuntime.path("source").asText()).isEqualTo("missing");
        assertThat(maxRuntime.path("reason").asText()).isNotBlank();
    }

    /** HTTP 保留显式空文本，并将真正缺失的属性序列化为 null。 */
    @Test
    @WithMockUser(roles = "ADMIN")
    void taskDefaultsSerializeMissingAndExplicitEmptyValues() throws Exception {
        MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource(
                "systemEnvironment",
                Map.of("TRAINING_CLOUDS_AUTODL_IMAGEUUID", "")
        ));
        SystemConfigRepository repository = mock(SystemConfigRepository.class);
        when(repository.findAllById(any())).thenReturn(List.of());
        doReturn(new AutoDlTaskDefaultsService(environment, repository).getTaskDefaults())
                .when(taskDefaultsService)
                .getTaskDefaults();

        MvcResult result = mockMvc.perform(get(TASK_DEFAULTS_PATH))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode fields = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("fields");

        JsonNode imageUuid = fieldByKey(fields, "imageUuid");
        assertThat(imageUuid.path("value").isTextual()).isTrue();
        assertThat(imageUuid.path("value").textValue()).isEmpty();
        assertThat(imageUuid.path("status").asText()).isEqualTo("missing");
        assertThat(imageUuid.path("source").asText()).isEqualTo("environment");
        assertThat(fieldByKey(fields, "maxRuntimeSeconds").path("value").isNull()).isTrue();
    }

    /** 旧的单项数据库值不影响实际派发配置，也不能覆盖诊断显示。 */
    @Test
    @WithMockUser(roles = "ADMIN")
    void taskDefaultsIgnoreObsoleteIndividualDatabaseOverride() throws Exception {
        jdbcTemplate.update(
                "insert into system_config (config_key, config_value, updated_at) values (?, ?, current_timestamp)",
                TASK_DEFAULTS_DB_KEY,
                ""
        );

        MvcResult result = mockMvc.perform(get(TASK_DEFAULTS_PATH))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode imageUuid = fieldByKey(
                objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("fields"),
                "imageUuid"
        );
        assertThat(imageUuid.path("value").isTextual()).isTrue();
        assertThat(imageUuid.path("value").textValue()).isEqualTo("config-file-image");
        assertThat(imageUuid.path("status").asText()).isEqualTo("valid");
        assertThat(imageUuid.path("source").asText()).isEqualTo("configuration-file");
    }

    /** 诊断组合 8081 可达性、地址来源、脱敏当前 Token、完整默认值键和最近失败测通结果。 */
    @Test
    @WithMockUser(roles = "ADMIN")
    void diagnosticsCombineDefaultsAndLatestFailedSavedTokenTestWithoutSecrets() throws Exception {
        jdbcTemplate.update(
                "insert into system_config (config_key, config_value, updated_at) values (?, ?, current_timestamp)",
                TASK_DEFAULTS_DB_KEY,
                "image-db-001"
        );
        String address = "https://autodl-diagnostics.example.test";
        String token = "autodl-token-diagnostics-1234";
        String failedDetail = "AutoDL probe failed for token " + token;

        mockMvc.perform(put(CONNECTION_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"baseUrl\":\"" + address + "\"}"))
                .andExpect(status().isOk());

        JsonNode created = createToken("autodl-diagnostics-test", token);
        String tokenId = created.path("id").asText();
        mockMvc.perform(post(TOKENS_PATH + "/" + tokenId + "/select"))
                .andExpect(status().isOk());
        mockMvc.perform(post(TOKENS_PATH + "/" + tokenId + "/test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true));
        ECI_MANAGER.failTokenTest(failedDetail);
        mockMvc.perform(post(TOKENS_PATH + "/" + tokenId + "/test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(false));

        MvcResult result = mockMvc.perform(get(DIAGNOSTICS_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.eciManagerReachable").value(true))
                .andExpect(jsonPath("$.data.autodl.baseUrl").value(address))
                .andExpect(jsonPath("$.data.autodl.source").value("database"))
                .andExpect(jsonPath("$.data.currentToken.configured").value(true))
                .andExpect(jsonPath("$.data.currentToken.tokenHint").value(
                        org.hamcrest.Matchers.containsString("****")
                ))
                .andExpect(jsonPath("$.data.lastTokenTest.ok").value(false))
                .andExpect(jsonPath("$.data.lastTokenTest.detail").value(
                        org.hamcrest.Matchers.containsString("AutoDL probe failed")
                ))
                .andReturn();

        JsonNode properties = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("taskDefaultsProperties");
        assertThat(fieldKeys(properties)).containsExactlyInAnyOrder(
                "training.clouds.autodl.image-uuid",
                "training.clouds.autodl.gpu-name-set",
                "training.clouds.autodl.gpu-count",
                "training.clouds.autodl.cuda-version",
                "training.clouds.autodl.cpu-num-from",
                "training.clouds.autodl.cpu-num-to",
                "training.clouds.autodl.memory-size-from-gib",
                "training.clouds.autodl.memory-size-to-gib",
                "training.clouds.autodl.price-from-milli",
                "training.clouds.autodl.price-to-milli",
                "training.clouds.autodl.deployment-type",
                "training.clouds.autodl.reuse-container",
                "training.clouds.autodl.max-runtime-seconds"
        );
        Map<String, String> expectedSources = Map.ofEntries(
                Map.entry("training.clouds.autodl.image-uuid", "configuration-file"),
                Map.entry("training.clouds.autodl.gpu-name-set", "configuration-file"),
                Map.entry("training.clouds.autodl.gpu-count", "configuration-file"),
                Map.entry("training.clouds.autodl.cuda-version", "configuration-file"),
                Map.entry("training.clouds.autodl.cpu-num-from", "configuration-file"),
                Map.entry("training.clouds.autodl.cpu-num-to", "configuration-file"),
                Map.entry("training.clouds.autodl.memory-size-from-gib", "configuration-file"),
                Map.entry("training.clouds.autodl.memory-size-to-gib", "configuration-file"),
                Map.entry("training.clouds.autodl.price-from-milli", "configuration-file"),
                Map.entry("training.clouds.autodl.price-to-milli", "configuration-file"),
                Map.entry("training.clouds.autodl.deployment-type", "configuration-file"),
                Map.entry("training.clouds.autodl.reuse-container", "configuration-file"),
                Map.entry("training.clouds.autodl.max-runtime-seconds", "missing")
        );
        expectedSources.forEach((key, source) -> assertThat(fieldByKey(properties, key).path("source").asText())
                .as("Task Defaults 属性 %s 的来源", key)
                .isEqualTo(source));
        JsonNode deploymentType = fieldByKey(properties, "training.clouds.autodl.deployment-type");
        assertThat(deploymentType.path("value").isTextual()).isTrue();
        assertThat(deploymentType.path("value").textValue()).isEmpty();
        assertThat(deploymentType.path("status").asText()).isEqualTo("missing");
        assertThat(deploymentType.path("source").asText()).isEqualTo("configuration-file");
        assertThat(fieldByKey(properties, "training.clouds.autodl.price-from-milli").path("value").asText())
                .isEqualTo("100");
        assertThat(fieldByKey(properties, "training.clouds.autodl.price-to-milli").path("value").asText())
                .isEqualTo("9000");

        assertThat(result.getResponse().getContentAsString())
                .doesNotContain(token)
                .doesNotContain(FakeEciManagerServer.API_KEY)
                .doesNotContain(OSS_SECRET)
                .doesNotContain(RAW_CLOUD_RESPONSE);
    }

    /** 8081 健康检查失败时诊断仍返回，并明确标记不可达。 */
    @Test
    @WithMockUser(roles = "ADMIN")
    void diagnosticsReportUnreachableEciManager() throws Exception {
        ECI_MANAGER.setHealthReachable(false);

        mockMvc.perform(get(DIAGNOSTICS_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eciManagerReachable").value(false));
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

    /** 按 key 查找 Task Defaults 字段或诊断属性，缺失时让测试直接失败。 */
    private static JsonNode fieldByKey(JsonNode fields, String key) {
        for (JsonNode field : fields) {
            if (key.equals(field.path("key").asText())) {
                return field;
            }
        }
        throw new AssertionError("缺少 Task Defaults 字段: " + key);
    }

    /** 提取字段或诊断属性 key，供列表完整性断言。 */
    private static List<String> fieldKeys(JsonNode fields) {
        List<String> keys = new ArrayList<>();
        fields.forEach(field -> keys.add(field.path("key").asText()));
        return keys;
    }

    /** 断言普通字段的有效状态、来源和值；数组值按逗号拼接比较。 */
    private static void assertField(JsonNode field, String status, String source, String expectedValue) {
        assertThat(field.path("status").asText()).isEqualTo(status);
        assertThat(field.path("source").asText()).isEqualTo(source);
        JsonNode value = field.path("value");
        if (value.isArray()) {
            List<String> values = new ArrayList<>();
            value.forEach(item -> values.add(item.asText()));
            assertThat(String.join(",", values)).isEqualTo(expectedValue);
        } else {
            assertThat(value.asText()).isEqualTo(expectedValue);
        }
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
        private volatile boolean healthReachable = true;
        private volatile boolean tokenTestOk = true;
        private volatile String tokenTestDetail = "";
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
            healthReachable = true;
            tokenTestOk = true;
            tokenTestDetail = "";
            lastSelectedToken = "";
            lastTestedToken = "";
        }

        /** 控制假 8081 健康检查是否可达。 */
        private void setHealthReachable(boolean reachable) {
            healthReachable = reachable;
        }

        /** 让下一次已保存 Token 测通返回失败详情。 */
        private void failTokenTest(String detail) {
            tokenTestOk = false;
            tokenTestDetail = detail;
        }

        /** 路由测试用 8081 API。 */
        private void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if ("GET".equals(method) && "/actuator/health".equals(path)) {
                write(exchange, healthReachable ? 200 : 503,
                        healthReachable ? "{\"status\":\"UP\"}" : "{\"status\":\"DOWN\"}");
                return;
            }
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
                String detail = tokenTestDetail.isBlank() ? "AutoDL probe ok" : tokenTestDetail;
                write(exchange, 200, """
                        {"success":true,"message":null,"data":{
                          "resource":"AUTODL",
                          "ok":%s,
                          "accessKeyHint":"****",
                          "detail":"%s",
                          "rawResponse":"%s"
                        }}
                        """.formatted(tokenTestOk, detail, RAW_CLOUD_RESPONSE));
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
