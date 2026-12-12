package com.xjicloud.eci.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 本机假 AutoDL 私有云弹性部署服务，供 provider 与生命周期测试使用；CI 不连真云。
 * <p>
 * 只实现工单 02 用到的 4 个官方接口：创建、部署列表、停止、删除。
 */
public final class FakeAutodlDeploymentApi implements AutoCloseable {

    public record Request(String method, String path, String authorization, JsonNode body) {
    }

    private final HttpServer server;
    private final ObjectMapper mapper = new ObjectMapper();
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private final Map<String, String> deployments = new ConcurrentHashMap<>();
    private final Map<String, String> deploymentNames = new ConcurrentHashMap<>();
    private final AtomicInteger sequence = new AtomicInteger();
    private final AtomicInteger created = new AtomicInteger();
    private volatile boolean tokenAuthorized = true;
    private volatile int deleteFailureStatus = 0;
    private volatile String deleteFailureBody = "{}";
    private volatile int stopFailureStatus = 0;
    private volatile String stopFailureBody = "{}";
    private volatile int createFailureStatus = 0;
    private volatile String createRejectionBody = null;
    private volatile int listFailureStatus = 0;
    private volatile String listBodyOverride = null;
    private volatile boolean echoToken = false;

    private FakeAutodlDeploymentApi(HttpServer server) {
        this.server = server;
    }

    public static FakeAutodlDeploymentApi start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        FakeAutodlDeploymentApi api = new FakeAutodlDeploymentApi(server);
        server.createContext("/", api::handle);
        server.start();
        return api;
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public List<Request> requests() {
        return List.copyOf(requests);
    }

    public List<Request> requests(String method, String path) {
        return requests.stream().filter(r -> method.equals(r.method()) && path.equals(r.path())).toList();
    }

    public Map<String, String> deployments() {
        return Map.copyOf(deployments);
    }

    public void presetDeployment(String uuid, String status) {
        deployments.put(uuid, status);
    }

    public void setTokenAuthorized(boolean tokenAuthorized) {
        this.tokenAuthorized = tokenAuthorized;
    }

    /** 令停止部署返回指定 HTTP 状态与响应体（模拟停止失败）。 */
    public void failStopWith(int status, String body) {
        this.stopFailureStatus = status;
        this.stopFailureBody = body == null || body.isBlank() ? "{}" : body;
    }

    /** 令 DELETE 部署返回指定 HTTP 状态（模拟清理失败）。 */
    public void failDeleteWith(int status) {
        failDeleteWith(status, "{}");
    }

    /** 令 DELETE 部署返回指定 HTTP 状态与响应体（模拟资源级/路由级 404 等）。 */
    public void failDeleteWith(int status, String body) {
        this.deleteFailureStatus = status;
        this.deleteFailureBody = body == null || body.isBlank() ? "{}" : body;
    }

    /** 令下一次创建在已落库后返回指定 HTTP 状态（模拟创建响应丢失）。 */
    public void failCreateAfterPersisting(int status) {
        this.createFailureStatus = status;
    }

    public void rejectCreate(String body) {
        this.createRejectionBody = body;
    }

    /** 令上游在 code/msg 里回显 Authorization 头（模拟 Token 泄漏）。 */
    public void echoTokenInErrors(boolean echo) {
        this.echoToken = echo;
    }

    /** 已实际创建（落库）的部署数。 */
    public int createdDeployments() {
        return created.get();
    }

    /** 令部署列表返回指定 HTTP 状态（模拟查询失败）。 */
    public void failListWith(int status) {
        this.listFailureStatus = status;
    }

    /** 令部署列表直接返回给定响应体（模拟结构异常 / 分页超限 / 缺 uuid 等不可信列表）。 */
    public void answerListWith(String body) {
        this.listBodyOverride = body;
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        JsonNode json = body.isBlank() ? mapper.createObjectNode() : mapper.readTree(body);
        requests.add(new Request(method, path, exchange.getRequestHeaders().getFirst("Authorization"), json));

        if (!tokenAuthorized) {
            write(exchange, 401, "{\"code\":\"Unauthorized\",\"msg\":\"invalid token\"}");
            return;
        }
        if (echoToken) {
            String token = exchange.getRequestHeaders().getFirst("Authorization");
            write(exchange, 200, "{\"code\":\"Forbidden\",\"msg\":\"invalid token "
                    + token + "\",\"data\":null}");
            return;
        }
        if ("POST".equals(method) && AutodlDeploymentProvider.CREATE_PATH.equals(path)) {
            if (createRejectionBody != null) {
                write(exchange, 200, createRejectionBody);
                return;
            }
            String uuid = "autodl-dep-" + sequence.incrementAndGet();
            deployments.put(uuid, "running");
            deploymentNames.put(uuid, json.path("name").asText(""));
            created.incrementAndGet();
            if (createFailureStatus != 0) {
                write(exchange, createFailureStatus, "{\"code\":\"InternalError\",\"msg\":\"gateway\"}");
                return;
            }
            write(exchange, 200, "{\"code\":\"Success\",\"msg\":\"\",\"data\":{\"deployment_uuid\":\""
                    + uuid + "\"}}");
            return;
        }
        if ("POST".equals(method) && AutodlDeploymentProvider.LIST_PATH.equals(path)) {
            if (listFailureStatus != 0) {
                write(exchange, listFailureStatus, "{}");
                return;
            }
            String override = listBodyOverride;
            if (override != null) {
                write(exchange, 200, override);
                return;
            }
            write(exchange, 200, listResponse());
            return;
        }
        if ("PUT".equals(method) && AutodlDeploymentProvider.STOP_PATH.equals(path)) {
            if (stopFailureStatus != 0) {
                write(exchange, stopFailureStatus, stopFailureBody);
                return;
            }
            deployments.computeIfPresent(json.path("deployment_uuid").asText(""), (uuid, status) -> "stopped");
            write(exchange, 200, "{\"code\":\"Success\",\"msg\":\"\",\"data\":null}");
            return;
        }
        if ("DELETE".equals(method) && AutodlDeploymentProvider.CREATE_PATH.equals(path)) {
            if (deleteFailureStatus != 0) {
                write(exchange, deleteFailureStatus, deleteFailureBody);
                return;
            }
            String removed = json.path("deployment_uuid").asText("");
            deployments.remove(removed);
            deploymentNames.remove(removed);
            write(exchange, 200, "{\"code\":\"Success\",\"msg\":\"\",\"data\":null}");
            return;
        }
        write(exchange, 404, "{\"code\":\"NotFound\",\"msg\":\"no such api\"}");
    }

    private String listResponse() throws IOException {
        ObjectNode root = mapper.createObjectNode();
        root.put("code", "Success");
        root.put("msg", "");
        ObjectNode data = root.putObject("data");
        ArrayNode list = data.putArray("list");
        deployments.forEach((uuid, status) -> {
            ObjectNode item = list.addObject();
            item.put("uuid", uuid);
            item.put("name", deploymentNames.getOrDefault(uuid, ""));
            item.put("status", status);
            item.put("starting_num", "running".equals(status) ? 0 : 0);
            item.put("running_num", "running".equals(status) ? 1 : 0);
            item.put("finished_num", 0);
        });
        data.put("page_index", 1);
        data.put("page_size", 100);
        data.put("max_page", 1);
        return mapper.writeValueAsString(root);
    }

    private void write(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
