package com.xjicloud.eci.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AutoDL provider 的官方 API 契约：本机假服务，CI 不连真云。
 */
class AutodlDeploymentProviderTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicReference<String> token = new AtomicReference<>("autodl-token-1");
    private FakeAutodlDeploymentApi api;
    private AutodlDeploymentProvider provider;

    @BeforeEach
    void setUp() throws Exception {
        api = FakeAutodlDeploymentApi.start();
        provider = new AutodlDeploymentProvider(api.baseUrl(), token::get, mapper);
    }

    @AfterEach
    void tearDown() {
        api.close();
    }

    @Test
    void missingPrivateImageIsAConfirmedRejection() {
        api.rejectCreate("{\"code\":\"RecordNotFoundError\",\"msg\":\"私有镜像不存在\"}");
        assertThatThrownBy(() -> provider.create(spec(), "client-token-1"))
                .isInstanceOfSatisfying(CloudOperationException.class, ex -> {
                    assertThat(ex.kind()).isEqualTo(CloudOperationKind.REJECTED);
                    assertThat(ex.getMessage()).contains("私有镜像不存在");
                });
        assertThat(api.createdDeployments()).isZero();
    }

    @Test
    void reconciliationOnlyQueriesAndDoesNotCreate() {
        assertThat(provider.reconcileCreate(spec(), "unknown-execution")).isNull();
        assertThat(api.requests("POST", AutodlDeploymentProvider.CREATE_PATH)).isEmpty();
    }

    @Test
    void firstAttemptDoesNotDependOnDeploymentList() {
        api.failListWith(500);
        assertThat(provider.createFirstAttempt(spec(), "first-execution")).isEqualTo("autodl-dep-1");
        assertThat(api.requests("POST", AutodlDeploymentProvider.LIST_PATH)).isEmpty();
        assertThat(api.createdDeployments()).isEqualTo(1);
    }

    @Test
    void cudaVersionRangeIsInclusiveAndSentWithoutConversion() {
        for (int version : new int[]{110, 111, 1000, 1001}) {
            var input = specWith(new AutodlDeploymentSpec("image-db8346e037", List.of("RTX 4090"), version, 1,
                    4, 16, 16, 64, 100, 9000, "Container", true));
            if (version == 110 || version == 1001) {
                assertThatThrownBy(() -> provider.create(input, "cuda-" + version))
                        .isInstanceOf(CloudOperationException.class).hasMessageContaining("cudaVersion");
            } else {
                provider.create(input, "cuda-" + version);
                var requests = api.requests("POST", AutodlDeploymentProvider.CREATE_PATH);
                assertThat(requests.get(requests.size() - 1).body().path("container_template").path("cuda_v").asInt())
                        .isEqualTo(version);
            }
        }
    }

    @Test
    void createSendsOfficialContainerTemplateFields() {
        String uuid = provider.create(spec(), "client-token-1");

        assertThat(uuid).isEqualTo("autodl-dep-1");
        FakeAutodlDeploymentApi.Request request =
                api.requests("POST", AutodlDeploymentProvider.CREATE_PATH).get(0);
        assertThat(request.authorization()).isEqualTo("autodl-token-1");
        JsonNode body = request.body();
        assertThat(body.path("name").asText()).isEqualTo("training-1234-client-token-1");
        assertThat(body.path("deployment_type").asText()).isEqualTo("Container");
        assertThat(body.path("reuse_container").asBoolean()).isTrue();
        JsonNode template = body.path("container_template");
        assertThat(template.path("image_uuid").asText()).isEqualTo("image-db8346e037");
        assertThat(template.path("gpu_name_set").get(0).asText()).isEqualTo("RTX 4090");
        assertThat(template.path("cuda_v").asInt()).isEqualTo(118);
        assertThat(template.path("gpu_num").asInt()).isEqualTo(1);
        assertThat(template.path("cpu_num_from").asInt()).isEqualTo(4);
        assertThat(template.path("cpu_num_to").asInt()).isEqualTo(16);
        assertThat(template.path("memory_size_from").asInt()).isEqualTo(16);
        assertThat(template.path("memory_size_to").asInt()).isEqualTo(64);
        assertThat(template.path("price_from").asInt()).isEqualTo(100);
        assertThat(template.path("price_to").asInt()).isEqualTo(9000);
        assertThat(template.path("cmd").asText())
                .contains("/opt/3dgs/docker/entrypoint.sh")
                .contains("ROOT_DIR=/data")
                .contains("MAX_STEPS=15000");
    }

    @Test
    void commandSurvivesAutodlShellWrapperWithLiteralArguments() throws Exception {
        String value = "https://example.test/file?a=1&b=two 'quoted' $(false)";
        CreateSpec input = new CreateSpec("test", "image", 1, 1,
                Map.of("TEST_VALUE", value), null, null, "Never",
                List.of("/bin/bash"), List.of("-c", "printf '%s\\n%s\\n%s' \"$TEST_VALUE\" \"$1\" \"$2\"",
                        "test", value, "argument with spaces"),
                null, null, null, null, null, null, CloudProviders.AUTODL, null);
        String cmd = AutodlDeploymentProvider.buildCmd(input);
        Process p = new ProcessBuilder("bash", "-c", "bash -c \"" + cmd + "\"")
                .redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(p.waitFor()).isZero();
        assertThat(output).isEqualTo(value + "\n" + value + "\nargument with spaces");
    }

    @Test
    void autodlWrapperWritesCommandErrorsIntoItsLog() throws Exception {
        CreateSpec input = new CreateSpec("test", "image", 1, 1, Map.of(), null, null, "Never",
                List.of("/bin/bash"), List.of("-c", "echo diagnostic >&2; exit 7"),
                null, null, null, null, null, null, CloudProviders.AUTODL, null);
        var log = java.nio.file.Files.createTempFile("autodl-command", ".log");
        try {
            String cmd = AutodlDeploymentProvider.buildCmd(input);
            Process process = new ProcessBuilder("bash", "-c", "bash -c \"" + cmd + "\" > " + log).start();
            assertThat(process.waitFor()).isEqualTo(7);
            assertThat(java.nio.file.Files.readString(log)).contains("diagnostic");
        } finally {
            java.nio.file.Files.deleteIfExists(log);
        }
    }

    @Test
    void describeMapsRunningStoppedFailedAndMissing() {
        String uuid = provider.create(spec(), "client-token-1");
        assertThat(provider.describe(uuid).status()).isEqualTo("Running");

        api.presetDeployment(uuid, "stopped");
        assertThat(provider.describe(uuid).status()).isEqualTo("Stopped");

        api.presetDeployment(uuid, "failed");
        assertThat(provider.describe(uuid).status()).isEqualTo("Failed");

        assertThat(provider.describe("autodl-missing").status()).isEqualTo("NotFound");
    }

    @Test
    void deleteStopsThenDeletesAndIsIdempotent() {
        String uuid = provider.create(spec(), "client-token-1");

        provider.delete(uuid);

        List<FakeAutodlDeploymentApi.Request> stop = api.requests("PUT", AutodlDeploymentProvider.STOP_PATH);
        assertThat(stop).hasSize(1);
        assertThat(stop.get(0).body().path("operate").asText()).isEqualTo("stop");
        assertThat(stop.get(0).body().path("deployment_uuid").asText()).isEqualTo(uuid);
        assertThat(api.requests("DELETE", AutodlDeploymentProvider.CREATE_PATH)).hasSize(1);
        assertThat(api.deployments()).doesNotContainKey(uuid);

        provider.delete(uuid);
        assertThat(api.requests("DELETE", AutodlDeploymentProvider.CREATE_PATH)).hasSize(2);
    }

    @Test
    void tokenIsReadOnEveryCall() {
        provider.create(spec(), "client-token-1");
        token.set("autodl-token-2");
        provider.describe("autodl-dep-1");

        List<FakeAutodlDeploymentApi.Request> creates = api.requests("POST", AutodlDeploymentProvider.CREATE_PATH);
        List<FakeAutodlDeploymentApi.Request> lists = api.requests("POST", AutodlDeploymentProvider.LIST_PATH);
        assertThat(creates.get(0).authorization()).isEqualTo("autodl-token-1");
        assertThat(lists).isNotEmpty();
        assertThat(lists.get(lists.size() - 1).authorization()).isEqualTo("autodl-token-2");
    }

    @Test
    void createRejectsMissingAutodlDefaultsWithReadableReason() {
        CreateSpec missing = new CreateSpec("training-1", "image-x", 1, 1, Map.of(), null, null, "Never",
                List.of("/bin/true"), null, null, null, null, null, null, null, CloudProviders.AUTODL, null);

        assertThatThrownBy(() -> provider.create(missing, "client-token-1"))
                .isInstanceOf(CloudOperationException.class)
                .hasMessageContaining("autodl")
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.REJECTED);

        CreateSpec noImageUuid = specWith(new AutodlDeploymentSpec("", List.of("RTX 4090"), 118, 1,
                4, 16, 16, 64, 100, 9000, "Container", true));
        assertThatThrownBy(() -> provider.create(noImageUuid, "client-token-1"))
                .isInstanceOf(CloudOperationException.class)
                .hasMessageContaining("imageUuid")
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.REJECTED);
    }

    @Test
    void expiredTokenIsReportedWithoutLeakingSecrets() {
        api.setTokenAuthorized(false);

        assertThatThrownBy(() -> provider.create(spec(), "client-token-1"))
                .isInstanceOf(CloudOperationException.class)
                .hasMessageContaining("Token")
                .hasMessageNotContaining("autodl-token-1")
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.REJECTED);
    }

    @Test
    void deleteFailurePropagatesSoCleanupStaysUnconfirmed() {
        String uuid = provider.create(spec(), "client-token-1");
        api.failDeleteWith(500);

        assertThatThrownBy(() -> provider.delete(uuid))
                .isInstanceOf(CloudOperationException.class)
                .hasMessageContaining("HTTP 500");
        assertThat(api.deployments()).containsKey(uuid);
    }

    @Test
    void blankTokenRejectsWithConfigurationReason() {
        token.set("");
        assertThatThrownBy(() -> provider.create(spec(), "client-token-1"))
                .isInstanceOf(CloudOperationException.class)
                .hasMessageContaining("Token 未配置");
    }

    @Test
    void lostCreateResponseIsReconciledAfterRestartWithoutASecondDeployment() {
        api.failCreateAfterPersisting(502);

        assertThatThrownBy(() -> provider.create(spec(), "instance-uuid-1"))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.createdDeployments()).as("server did create the deployment").isEqualTo(1);

        // 模拟进程重启：新的 provider 实例，同一执行 token 重试
        AutodlDeploymentProvider restarted = new AutodlDeploymentProvider(api.baseUrl(), token::get, mapper);
        String reconciled = restarted.create(spec(), "instance-uuid-1");

        assertThat(reconciled).isEqualTo("autodl-dep-1");
        assertThat(api.createdDeployments()).as("retry must not create another billable deployment").isEqualTo(1);
        assertThat(api.deployments()).hasSize(1);
    }

    @Test
    void anotherExecutionTokenCreatesItsOwnDeployment() {
        String first = provider.create(spec(), "instance-uuid-1");
        String second = provider.create(spec(), "instance-uuid-2");

        assertThat(second).isNotEqualTo(first);
        assertThat(api.createdDeployments()).isEqualTo(2);
    }

    @Test
    void ambiguous404OnCleanupStaysRetryableUntilTheDeploymentIsGone() {
        String uuid = provider.create(spec(), "instance-uuid-1");
        api.failDeleteWith(404, "{}");

        assertThatThrownBy(() -> provider.delete(uuid))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.deployments()).containsKey(uuid);

        api.failDeleteWith(0);
        provider.delete(uuid);
        assertThat(api.deployments()).doesNotContainKey(uuid);
    }

    @Test
    void documentedAbsenceConfirmsCleanupEvenOn404() {
        String uuid = provider.create(spec(), "instance-uuid-1");
        api.failDeleteWith(404, "{\"code\":\"NotFound\",\"msg\":\"deployment not found\"}");

        assertThatCode(() -> provider.delete(uuid)).doesNotThrowAnyException();
    }

    @Test
    void businessRouteNotFoundDoesNotConfirmCleanup() {
        String uuid = provider.create(spec(), "client-token-1");
        api.failDeleteWith(200, "{\"code\":\"NotFound\",\"msg\":\"route not found\"}");

        assertThatThrownBy(() -> provider.delete(uuid))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.deployments()).containsKey(uuid);
    }

    @Test
    void businessRouteNotFoundOnStopDoesNotConfirmCleanup() {
        String uuid = provider.create(spec(), "client-token-1");
        api.failStopWith(200, "{\"code\":\"NotFound\",\"msg\":\"route not found\"}");

        assertThatThrownBy(() -> provider.delete(uuid))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.requests("DELETE", AutodlDeploymentProvider.CREATE_PATH)).isEmpty();
        assertThat(api.deployments()).containsKey(uuid);
    }

    @Test
    void businessDeploymentApiNotFoundDoesNotConfirmCleanup() {
        String uuid = provider.create(spec(), "client-token-1");
        api.failDeleteWith(200, "{\"code\":\"NotFound\",\"msg\":\"deployment API not found\"}");

        assertThatThrownBy(() -> provider.delete(uuid))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.deployments()).containsKey(uuid);
    }

    @Test
    void businessDeploymentNotFoundConfirmsCleanup() {
        String uuid = provider.create(spec(), "client-token-1");
        api.failDeleteWith(200, "{\"code\":\"NotFound\",\"msg\":\"deployment not found\"}");

        assertThatCode(() -> provider.delete(uuid)).doesNotThrowAnyException();
    }

    @Test
    void upstreamErrorThatEchoesTheTokenIsRedacted() {
        token.set("autodl-token-echo-secret");
        api.echoTokenInErrors(true);

        assertThatThrownBy(() -> provider.describe("autodl-dep-1"))
                .isInstanceOf(CloudOperationException.class)
                .hasMessageNotContaining("autodl-token-echo-secret")
                .hasMessageContaining("***");
    }

    @Test
    void reconciliationRefusesToCreateWhenTheListStructureIsInvalid() {
        api.answerListWith("{\"code\":\"Success\",\"msg\":\"\",\"data\":{}}");

        assertThatThrownBy(() -> provider.create(spec(), "instance-uuid-1"))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.createdDeployments()).as("uncertain list must not create a deployment").isZero();
    }

    @Test
    void reconciliationRefusesToCreateWhenThePageLimitWouldBeExceeded() {
        api.answerListWith("{\"code\":\"Success\",\"msg\":\"\","
                + "\"data\":{\"list\":[],\"max_page\":99}}");

        assertThatThrownBy(() -> provider.create(spec(), "instance-uuid-1"))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.createdDeployments()).isZero();
    }

    @Test
    void reconciliationRefusesToCreateWhenMaxPageIsMissing() {
        api.answerListWith("{\"code\":\"Success\",\"msg\":\"\",\"data\":{\"list\":[]}}");

        assertThatThrownBy(() -> provider.create(spec(), "instance-uuid-1"))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.createdDeployments()).isZero();
    }

    @Test
    void reconciliationRefusesToCreateWhenMaxPageIsLessThanOne() {
        api.answerListWith("{\"code\":\"Success\",\"msg\":\"\","
                + "\"data\":{\"list\":[],\"max_page\":0}}");

        assertThatThrownBy(() -> provider.create(spec(), "instance-uuid-1"))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.createdDeployments()).isZero();
    }

    @Test
    void reconciliationRefusesToCreateWhenTheMatchedDeploymentHasNoUuid() {
        api.answerListWith("{\"code\":\"Success\",\"msg\":\"\",\"data\":{\"list\":["
                + "{\"name\":\"training-1234-instance-uuid-1\"}],\"max_page\":1}}");

        assertThatThrownBy(() -> provider.create(spec(), "instance-uuid-1"))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.createdDeployments()).isZero();
    }

    @Test
    void reconciliationRefusesToCreateWhenTheListQueryFails() {
        api.failListWith(502);

        assertThatThrownBy(() -> provider.create(spec(), "instance-uuid-1"))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.createdDeployments()).isZero();
    }

    @Test
    void describeDoesNotConfirmAbsenceWhenTheListIsUnreliable() {
        api.answerListWith("{\"code\":\"Success\",\"data\":{}}");

        assertThatThrownBy(() -> provider.describe("autodl-dep-1"))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
    }

    @Test
    void routeLevelJson404StaysRetryableForCleanup() {
        String uuid = provider.create(spec(), "instance-uuid-1");
        api.failDeleteWith(404, "{\"code\":\"NotFound\",\"msg\":\"route not found\"}");

        assertThatThrownBy(() -> provider.delete(uuid))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.deployments()).containsKey(uuid);
    }

    @Test
    void nonJson404StaysRetryableForCleanup() {
        String uuid = provider.create(spec(), "instance-uuid-1");
        api.failDeleteWith(404, "<html>404 Not Found</html>");

        assertThatThrownBy(() -> provider.delete(uuid))
                .isInstanceOf(CloudOperationException.class)
                .extracting(ex -> ((CloudOperationException) ex).kind())
                .isEqualTo(CloudOperationKind.RETRYABLE);
        assertThat(api.deployments()).containsKey(uuid);
    }

    private CreateSpec spec() {
        return specWith(new AutodlDeploymentSpec("image-db8346e037", List.of("RTX 4090"), 118, 1,
                4, 16, 16, 64, 100, 9000, "Container", true));
    }

    private CreateSpec specWith(AutodlDeploymentSpec autodl) {
        return new CreateSpec("training-1234", "image-x", 16, 60,
                Map.of("ROOT_DIR", "/data", "MAX_STEPS", "15000"), null, 1, "Never",
                List.of("/opt/3dgs/docker/entrypoint.sh"), List.of("shell", "python3 -c 'print(1)'"),
                null, null, "cn-hangzhou", null, "vsw-1", "sg-1", CloudProviders.AUTODL, autodl);
    }
}
