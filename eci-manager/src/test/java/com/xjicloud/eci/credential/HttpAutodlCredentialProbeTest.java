package com.xjicloud.eci.credential;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.xjicloud.eci.config.AutodlProperties;
import com.xjicloud.eci.credential.dto.RuntimeCredentialTestResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 只读探针的 HTTP 契约：本机假 AutoDL 服务，CI 不连真云。不是 SUT 替身。
 */
class HttpAutodlCredentialProbeTest {

    private static final String TOKEN = "autodl-token-abcd1234";

    private final AtomicReference<Reply> reply = new AtomicReference<>();
    private final AtomicReference<Captured> captured = new AtomicReference<>();
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(HttpAutodlCredentialProbe.DEPLOYMENT_LIST_PATH, exchange -> {
            captured.set(new Captured(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            Reply current = reply.get();
            byte[] body = current.body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(current.status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void successProbeSendsTokenAndDeploymentListRequest() {
        reply.set(new Reply(200, "{\"code\":\"Success\",\"msg\":\"\",\"data\":{\"list\":[]}}"));
        AutodlCredentialProbe probe = probeAt(baseUrl() + "/");

        assertThatCode(() -> probe.probeToken(TOKEN)).doesNotThrowAnyException();

        Captured request = captured.get();
        assertThat(request.method).isEqualTo("POST");
        assertThat(request.path).isEqualTo(HttpAutodlCredentialProbe.DEPLOYMENT_LIST_PATH);
        assertThat(request.authorization).isEqualTo(TOKEN);
        assertThat(request.body).contains("\"page_index\":1").contains("\"page_size\":1");
    }

    @Test
    void unauthorizedTokenThrowsWithHttpStatus() {
        reply.set(new Reply(401, "{\"code\":\"Unauthorized\",\"msg\":\"invalid token\"}"));
        AutodlCredentialProbe probe = probeAt(baseUrl());

        assertThatThrownBy(() -> probe.probeToken(TOKEN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("401")
                .hasMessageContaining("Token");
    }

    @Test
    void businessErrorCodeThrowsWithServerMessage() {
        reply.set(new Reply(200, "{\"code\":\"PermissionDenied\",\"msg\":\"token 无权限\",\"data\":null}"));
        AutodlCredentialProbe probe = probeAt(baseUrl());

        assertThatThrownBy(() -> probe.probeToken(TOKEN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PermissionDenied")
                .hasMessageContaining("token 无权限");
    }

    @Test
    void upstreamErrorThatEchoesTheCurrentTokenIsRedacted() {
        reply.set(new Reply(200, "{\"code\":\"PermissionDenied\",\"msg\":\"invalid token " + TOKEN + "\"}"));
        AutodlCredentialProbe probe = probeAt(baseUrl());

        assertThatThrownBy(() -> probe.probeToken(TOKEN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("***")
                .hasMessageNotContaining(TOKEN);

        RuntimeCredentialTestResult result = testerAt(baseUrl()).test(TOKEN, "");
        assertThat(result.isOk()).isFalse();
        assertThat(result.getDetail()).doesNotContain(TOKEN).contains("***");
    }

    @Test
    void upstreamErrorThatEchoesTheDraftTokenIsRedacted() {
        String draft = "autodl-draft-token-9988";
        reply.set(new Reply(200, "{\"code\":\"PermissionDenied\",\"msg\":\"invalid token " + draft + "\"}"));

        RuntimeCredentialTestResult result = testerAt(baseUrl()).test(draft, "");

        assertThat(result.isOk()).isFalse();
        assertThat(result.getDetail()).doesNotContain(draft).contains("***");
        assertThat(result.getAccessKeyHint()).doesNotContain(draft);
    }

    @Test
    void nonJsonResponseThrowsReadableError() {
        reply.set(new Reply(200, "<html>bad gateway</html>"));
        AutodlCredentialProbe probe = probeAt(baseUrl());

        assertThatThrownBy(() -> probe.probeToken(TOKEN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("非 JSON");
    }

    @Test
    void serverErrorThrowsWithStatus() {
        reply.set(new Reply(502, ""));
        AutodlCredentialProbe probe = probeAt(baseUrl());

        assertThatThrownBy(() -> probe.probeToken(TOKEN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("502");
    }

    @Test
    void connectionRefusedThrowsConnectError() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        AutodlCredentialProbe probe = new HttpAutodlCredentialProbe("http://127.0.0.1:" + closedPort, new ObjectMapper());

        assertThatThrownBy(() -> probe.probeToken(TOKEN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("连接失败");
    }

    @Test
    void blankBaseUrlThrowsConfigError() {
        AutodlCredentialProbe probe = new HttpAutodlCredentialProbe("", new ObjectMapper());

        assertThatThrownBy(() -> probe.probeToken(TOKEN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("服务地址未配置");
    }

    @Test
    void testerMapsSuccessfulProbeToOk() {
        reply.set(new Reply(200, "{\"code\":\"Success\",\"msg\":\"\",\"data\":{\"list\":[]}}"));

        RuntimeCredentialTestResult result = testerAt(baseUrl()).test(TOKEN, "");

        assertThat(result.getResource()).isEqualTo("AUTODL");
        assertThat(result.isOk()).isTrue();
        assertThat(result.getAccessKeyHint()).isEqualTo(CredentialHint.mask(TOKEN));
        assertThat(result.getDetail()).isEmpty();
        assertThat(captured.get().authorization).isEqualTo(TOKEN);
    }

    @Test
    void testerMapsUnauthorizedProbeToOkFalse() {
        reply.set(new Reply(401, "{\"code\":\"Unauthorized\",\"msg\":\"invalid token\"}"));

        RuntimeCredentialTestResult result = testerAt(baseUrl()).test(TOKEN, "");

        assertThat(result.isOk()).isFalse();
        assertThat(result.getDetail()).contains("401");
        assertThat(result.getDetail()).doesNotContain(TOKEN);
        assertThat(result.getAccessKeyHint()).doesNotContain(TOKEN);
    }

    private static AutodlCredentialTester testerAt(String baseUrl) {
        AutodlProperties properties = new AutodlProperties();
        properties.setBaseUrl(baseUrl);
        return new AutodlCredentialTester(properties, new HttpAutodlCredentialProbe(baseUrl, new ObjectMapper()));
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static AutodlCredentialProbe probeAt(String baseUrl) {
        return new HttpAutodlCredentialProbe(baseUrl, new ObjectMapper());
    }

    private record Reply(int status, String body) {
    }

    private record Captured(String method, String path, String authorization, String body) {
    }
}
