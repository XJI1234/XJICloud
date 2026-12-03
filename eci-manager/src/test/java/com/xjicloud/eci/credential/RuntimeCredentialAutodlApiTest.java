package com.xjicloud.eci.credential;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code resource=AUTODL}：单 token 保存、脱敏读取与只读测通。探针用记录替身，CI 不连真云。
 */
@SpringBootTest(properties = {
        "eci.mock=true",
        "eci.api-key=test-api-key",
        "eci.autodl.base-url=https://autodl.example.test",
        "spring.datasource.url=jdbc:h2:mem:eci-autodl-cred;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
@Import(RuntimeCredentialAutodlApiTest.RecordingProbeConfig.class)
@Sql(statements = "DELETE FROM eci_runtime_config WHERE config_key LIKE 'current.AUTODL.%'",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class RuntimeCredentialAutodlApiTest {

    private static final String PATH = "/api/v1/eci/runtime-credentials";
    private static final String TEST_PATH = PATH + "/test";
    private static final String API_KEY = "test-api-key";
    private static final String TOKEN = "autodl-token-abcd1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RecordingAutodlCredentialProbe probe;

    @BeforeEach
    void resetProbe() {
        probe.reset();
    }

    @Test
    void getShowsAutodlUnconfiguredWithoutToken() throws Exception {
        MvcResult result = mockMvc.perform(get(PATH).header("X-Api-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resources.AUTODL.configured").value(false))
                .andExpect(jsonPath("$.data.resources.AUTODL.accessKeyHint").value(""))
                .andExpect(jsonPath("$.data.resources.AUTODL.mode").value("TOKEN"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("\"token\"");
    }

    @Test
    void putTokenSavesAndGetReturnsMaskedHint() throws Exception {
        putToken(TOKEN);

        MvcResult getResult = mockMvc.perform(get(PATH).header("X-Api-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resources.AUTODL.configured").value(true))
                .andExpect(jsonPath("$.data.resources.AUTODL.accessKeyHint").value(CredentialHint.mask(TOKEN)))
                .andReturn();

        assertThat(getResult.getResponse().getContentAsString()).doesNotContain(TOKEN);
        assertThat(probe.calls()).isZero();
    }

    @Test
    void putWithoutTokenReturns400() throws Exception {
        mockMvc.perform(put(PATH)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("token")));
    }

    @Test
    void putTokenKeepsAliyunResourcesUnconfigured() throws Exception {
        putToken(TOKEN);

        mockMvc.perform(get(PATH).header("X-Api-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resources.ECI_OPENAPI.configured").value(false))
                .andExpect(jsonPath("$.data.resources.ECI_OPENAPI.mode").value("MOCK"))
                .andExpect(jsonPath("$.data.resources.OSS.configured").value(false));
    }

    @Test
    void testEndpointRejectsMissingApiKey() throws Exception {
        mockMvc.perform(post(TEST_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\"}"))
                .andExpect(status().isUnauthorized());

        assertThat(probe.calls()).isZero();
    }

    @Test
    void testUsesSavedTokenWhenBodyOmitsToken() throws Exception {
        putToken(TOKEN);

        MvcResult result = mockMvc.perform(post(TEST_PATH)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resource").value("AUTODL"))
                .andExpect(jsonPath("$.data.ok").value(true))
                .andExpect(jsonPath("$.data.accessKeyHint").value(CredentialHint.mask(TOKEN)))
                .andExpect(jsonPath("$.data.detail").value(""))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain(TOKEN);
        assertThat(probe.calls()).isEqualTo(1);
        assertThat(probe.lastToken()).isEqualTo(TOKEN);
        assertSavedHint(CredentialHint.mask(TOKEN));
    }

    @Test
    void testDraftTokenDoesNotReplaceSavedToken() throws Exception {
        putToken(TOKEN);
        String draft = "autodl-draft-token-9999";

        mockMvc.perform(post(TEST_PATH)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\",\"token\":\"" + draft + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true))
                .andExpect(jsonPath("$.data.accessKeyHint").value(CredentialHint.mask(draft)));

        assertThat(probe.calls()).isEqualTo(1);
        assertThat(probe.lastToken()).isEqualTo(draft);
        assertSavedHint(CredentialHint.mask(TOKEN));
    }

    @Test
    void testWithoutSavedOrDraftTokenReturns400() throws Exception {
        mockMvc.perform(post(TEST_PATH)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Token")));

        assertThat(probe.calls()).isZero();
    }

    @Test
    void replacedTokenIsUsedByNextProbe() throws Exception {
        String first = "autodl-token-first-0001";
        String second = "autodl-token-second-0002";
        putToken(first);
        postSavedTokenTest();
        assertThat(probe.lastToken()).isEqualTo(first);

        putToken(second);
        postSavedTokenTest();
        assertThat(probe.lastToken()).isEqualTo(second);
        assertThat(probe.calls()).isEqualTo(2);
        assertSavedHint(CredentialHint.mask(second));
    }

    @Test
    void probeFailureReturnsOkFalseWithoutToken() throws Exception {
        putToken(TOKEN);
        probe.failWith(new IllegalStateException("AutoDL Token 无效或权限不足（HTTP 401）"));

        MvcResult result = mockMvc.perform(post(TEST_PATH)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(false))
                .andExpect(jsonPath("$.data.detail").value(org.hamcrest.Matchers.containsString("401")))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain(TOKEN);
        assertThat(probe.calls()).isEqualTo(1);
        assertSavedHint(CredentialHint.mask(TOKEN));
    }

    @Test
    void networkFailureReportsConnectError() throws Exception {
        putToken(TOKEN);
        probe.failWith(new IllegalStateException("AutoDL 连接失败，请检查服务地址与网络: Connection refused"));

        mockMvc.perform(post(TEST_PATH)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(false))
                .andExpect(jsonPath("$.data.detail").value(org.hamcrest.Matchers.containsString("连接失败")));
    }

    private void putToken(String token) throws Exception {
        MvcResult result = mockMvc.perform(put(PATH)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\",\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resources.AUTODL.configured").value(true))
                .andExpect(jsonPath("$.data.resources.AUTODL.accessKeyHint").value(CredentialHint.mask(token)))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain(token);
    }

    private void postSavedTokenTest() throws Exception {
        mockMvc.perform(post(TEST_PATH)
                        .header("X-Api-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resource\":\"AUTODL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true));
    }

    private void assertSavedHint(String expectedHint) throws Exception {
        MvcResult result = mockMvc.perform(get(PATH).header("X-Api-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resources.AUTODL.accessKeyHint").value(expectedHint))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("autodl-token-");
    }

    @TestConfiguration
    static class RecordingProbeConfig {
        @Bean
        @Primary
        RecordingAutodlCredentialProbe recordingAutodlCredentialProbe() {
            return new RecordingAutodlCredentialProbe();
        }
    }
}
