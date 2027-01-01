package com.hpny.framework.core.util;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用 JDK 自带的 {@code com.sun.net.httpserver.HttpServer} 起真实本地服务，不需要额外依赖。
 *
 * <p>响应体刻意用纯文本而不是 JSON：这里要验证的是 HTTP 行为（状态码、超时、重试、重定向），
 * 不是 JSON 解析——少一层转义就少一处测试自身的出错点。</p>
 */
class HttpUtilsTest {

    private static HttpServer server;
    private static String baseUrl;

    /** /flaky 端点：前两次返回 503，之后成功。 */
    private static final AtomicInteger flakyCounter = new AtomicInteger();

    /** /always-500 端点：记录被调用次数，用于验证 500 不被重试。 */
    private static final AtomicInteger serverErrorCounter = new AtomicInteger();

    /** /retry-429 端点：前两次返回 429，之后成功。 */
    private static final AtomicInteger tooManyRequestsCounter = new AtomicInteger();

    @BeforeAll
    static void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/ok", exchange -> respond(exchange, 200, "ok"));
        server.createContext("/not-found", exchange -> respond(exchange, 404, "missing"));
        server.createContext("/echo", HttpUtilsTest::echo);
        server.createContext("/always-500", exchange -> {
            serverErrorCounter.incrementAndGet();
            respond(exchange, 500, "boom");
        });
        server.createContext("/flaky", exchange -> {
            if (flakyCounter.incrementAndGet() <= 2) {
                respond(exchange, 503, "unavailable");
                return;
            }
            respond(exchange, 200, "recovered");
        });
        server.createContext("/retry-429", exchange -> {
            if (tooManyRequestsCounter.incrementAndGet() <= 2) {
                respond(exchange, 429, "slow down");
                return;
            }
            respond(exchange, 200, "recovered-429");
        });
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(500);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            respond(exchange, 200, "late");
        });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", baseUrl + "/ok");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });

        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
        exchange.getResponseHeaders().add("X-Probe", "http-utils-test");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    /** 把方法、Content-Type 与请求体原样拼回，供断言检查。 */
    private static void echo(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        respond(exchange, 200, "method=" + exchange.getRequestMethod()
                + ";contentType=" + (contentType == null ? "" : contentType)
                + ";body=" + body);
    }

    // ------------------------------------------------------------------ 基本调用

    @Test
    void getReturnsStatusBodyAndHeaders() {
        HttpResult result = HttpUtils.get(baseUrl + "/ok");

        assertEquals(200, result.statusCode());
        assertTrue(result.isSuccess());
        assertEquals("ok", result.body());
        assertEquals("http-utils-test", result.header("X-Probe").orElse(null));
    }

    @Test
    void nonSuccessStatusIsNotAnExceptionAndKeepsTheBody() {
        // 4xx 是合法响应：不抛异常，响应体必须可读——它往往带着排查信息
        HttpResult result = HttpUtils.get(baseUrl + "/not-found");

        assertEquals(404, result.statusCode());
        assertFalse(result.isSuccess());
        assertEquals("missing", result.body());
    }

    @Test
    void postJsonSendsBodyAndContentType() {
        HttpResult result = HttpUtils.postJson(baseUrl + "/echo", "{\"name\":\"alice\"}");

        assertEquals(200, result.statusCode());
        assertTrue(result.body().contains("method=POST"), result.body());
        assertTrue(result.body().contains("application/json"), result.body());
        assertTrue(result.body().contains("alice"), result.body());
    }

    @Test
    void postFormUrlEncodesFields() {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("name", "a b");
        form.put("empty", null);

        HttpResult result = HttpUtils.postForm(baseUrl + "/echo", form);

        assertTrue(result.body().contains("application/x-www-form-urlencoded"), result.body());
        assertTrue(result.body().contains("name=a+b"), "空格应被编码为 +：" + result.body());
        assertTrue(result.body().contains("empty="), result.body());
    }

    @Test
    void postFormAcceptsNullFormAsEmptyBody() {
        HttpResult result = HttpUtils.postForm(baseUrl + "/echo", null);

        assertEquals(200, result.statusCode());
        assertTrue(result.body().contains("method=POST"), result.body());
        assertTrue(result.body().endsWith("body="), result.body());
    }

    // ------------------------------------------------------------------ 超时与重定向

    @Test
    void requestTimeoutIsHonored() {
        HttpClient client = HttpUtils.newClient();

        HttpTransportException ex = assertThrows(HttpTransportException.class,
                () -> HttpUtils.get(client, baseUrl + "/slow", Duration.ofMillis(100)));

        assertNotNull(ex.getCause());
        assertTrue(ex.getUri().contains("/slow"));
    }

    @Test
    void redirectIsNotFollowedByDefault() {
        HttpResult result = HttpUtils.get(baseUrl + "/redirect");

        assertEquals(302, result.statusCode());
        assertFalse(result.isSuccess());
    }

    @Test
    void redirectCanBeOptedInto() {
        HttpClient following = HttpUtils.newClient(HttpUtils.DEFAULT_CONNECT_TIMEOUT, true);

        HttpResult result = HttpUtils.get(following, baseUrl + "/redirect", HttpUtils.DEFAULT_REQUEST_TIMEOUT);

        assertEquals(200, result.statusCode());
        assertEquals("ok", result.body());
    }

    // ------------------------------------------------------------------ 重试

    @Test
    void retriesOnRetryableStatusThenSucceeds() {
        flakyCounter.set(0);
        HttpClient client = HttpUtils.newClient();

        HttpResult result = HttpUtils.getWithRetry(client, baseUrl + "/flaky",
                HttpUtils.DEFAULT_REQUEST_TIMEOUT, 3);

        assertEquals(200, result.statusCode());
        assertEquals(3, flakyCounter.get(), "应当在第 3 次尝试时成功");
    }

    @Test
    void doesNotRetryOn500() {
        // 500 通常是确定性缺陷，重试只会放大下游压力，因此只调用一次就返回
        serverErrorCounter.set(0);
        HttpClient client = HttpUtils.newClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/always-500")).GET().build();

        HttpResult result = HttpUtils.sendWithRetry(client, request, 3, Duration.ofMillis(1));

        assertEquals(500, result.statusCode());
        assertEquals(1, serverErrorCounter.get());
    }

    @Test
    void retriesOn429ThenSucceeds() {
        tooManyRequestsCounter.set(0);
        HttpClient client = HttpUtils.newClient();

        HttpResult result = HttpUtils.getWithRetry(client, baseUrl + "/retry-429",
                HttpUtils.DEFAULT_REQUEST_TIMEOUT, 3);

        assertEquals(200, result.statusCode());
        assertEquals("recovered-429", result.body());
        assertEquals(3, tooManyRequestsCounter.get(), "应当在第 3 次尝试时成功");
    }

    @Test
    void retriesOptionsAsAnIdempotentMethod() {
        HttpClient client = HttpUtils.newClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/ok"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResult result = HttpUtils.sendWithRetry(client, request, 2, Duration.ofMillis(1));

        assertEquals(200, result.statusCode());
        assertEquals("ok", result.body());
    }

    @Test
    void retriesTransportFailuresAndFinallyThrows() {
        // 指向一个未监听端口：每次都是连接被拒，最终应抛最后一次的传输异常
        HttpClient client = HttpUtils.newClient();

        HttpTransportException ex = assertThrows(HttpTransportException.class,
                () -> HttpUtils.getWithRetry(client, "http://127.0.0.1:1/never",
                        Duration.ofMillis(200), 2));

        assertNotNull(ex.getCause());
        assertTrue(ex.getMessage().contains("失败"));
    }

    @Test
    void refusesToRetryNonIdempotentMethods() {
        HttpClient client = HttpUtils.newClient();
        HttpRequest post = HttpRequest.newBuilder(URI.create(baseUrl + "/echo"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> HttpUtils.sendWithRetry(client, post, 3, Duration.ofMillis(1)));

        assertTrue(ex.getMessage().contains("幂等"), "异常信息应说明原因：" + ex.getMessage());
    }

    @Test
    void rejectsInvalidRetryArguments() {
        HttpClient client = HttpUtils.newClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/ok")).GET().build();

        assertThrows(IllegalArgumentException.class,
                () -> HttpUtils.sendWithRetry(client, request, 0, Duration.ofMillis(1)));
        assertThrows(NullPointerException.class,
                () -> HttpUtils.sendWithRetry(client, request, 2, null));
    }

    // ------------------------------------------------------------------ 结果对象

    @Test
    void resultNormalizesNullBody() {
        HttpHeaders headers = HttpHeaders.of(Map.of(), (a, b) -> true);
        HttpResult result = new HttpResult(204, null, headers);

        assertEquals("", result.body());
        assertTrue(result.isSuccess());
    }

    @Test
    void resultRejectsNullHeaders() {
        assertThrows(NullPointerException.class, () -> new HttpResult(200, "x", null));
    }

    @Test
    void successCoversOnlyTwoHundreds() {
        HttpHeaders empty = HttpHeaders.of(Map.of(), (a, b) -> true);
        assertTrue(new HttpResult(200, "", empty).isSuccess());
        assertTrue(new HttpResult(299, "", empty).isSuccess());
        assertFalse(new HttpResult(300, "", empty).isSuccess());
        assertFalse(new HttpResult(199, "", empty).isSuccess());
    }
}
