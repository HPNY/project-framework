package com.hpny.framework.http;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.core.util.HttpUtils;
import com.hpny.framework.logging.LogSanitizer;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 使用 JDK 自带的 {@code com.sun.net.httpserver.HttpServer} 与 Logback {@link ListAppender}
 * 验证 {@link SanitizedHttpClient}：日志中不出现原始密码/令牌，且调用方拿到的请求与响应不受影响。
 */
class SanitizedHttpClientTest {

    private static HttpServer server;
    private static String baseUrl;
    private static final AtomicReference<String> lastJsonRequestBody = new AtomicReference<>();
    private static final AtomicReference<String> lastFormRequestBody = new AtomicReference<>();

    private Logger clientLogger;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeAll
    static void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/json", exchange -> {
            lastJsonRequestBody.set(readBody(exchange));
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.getResponseHeaders().add("Set-Cookie", "session=resp-cookie-secret");
            respond(exchange, 200, "{\"accessToken\":\"resp-secret\",\"username\":\"bob\"}");
        });
        server.createContext("/form", exchange -> {
            lastFormRequestBody.set(readBody(exchange));
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            respond(exchange, 200, "{\"refreshToken\":\"resp-form-secret\",\"ok\":true}");
        });
        server.createContext("/large", exchange -> {
            readBody(exchange);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            respond(exchange, 200, "{\"password\":\"resp-large-secret\",\"padding\":\""
                    + "x".repeat(200) + "\"}");
        });
        server.createContext("/text", exchange -> {
            readBody(exchange);
            exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
            respond(exchange, 200, "plain-response-secret");
        });
        server.createContext("/bad-json", exchange -> {
            readBody(exchange);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            respond(exchange, 200, "{bad-response-secret");
        });
        server.createContext("/empty", exchange -> {
            readBody(exchange);
            exchange.sendResponseHeaders(204, -1);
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

    @BeforeEach
    void attachLogAppender() {
        clientLogger = (Logger) LoggerFactory.getLogger(SanitizedHttpClient.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        clientLogger.setAdditive(false);
        clientLogger.setLevel(Level.INFO);
        clientLogger.addAppender(logAppender);
    }

    @AfterEach
    void detachLogAppender() {
        clientLogger.detachAppender(logAppender);
        logAppender.stop();
        clientLogger.setAdditive(true);
        clientLogger.setLevel(null);
    }

    @Test
    void logsMaskedJsonRequestAndResponseBodies() throws Exception {
        SanitizedHttpClient client = client(newLogging());
        String requestJson = "{\"username\":\"alice\",\"password\":\"req-secret\",\"token\":\"req-token\"}";

        HttpResponse<String> response = client.send(jsonPost("/json", requestJson), HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertEquals("{\"accessToken\":\"resp-secret\",\"username\":\"bob\"}", response.body());
        assertEquals(requestJson, lastJsonRequestBody.get(), "原始请求体必须原样送达服务端");

        String log = singleLog();
        assertTrue(log.contains("http_call outcome=success"), log);
        assertTrue(log.contains("method=POST"), log);
        assertTrue(log.contains("status=200"), log);
        assertTrue(log.contains("\"password\":\"***\""), log);
        assertTrue(log.contains("\"token\":\"***\""), log);
        assertTrue(log.contains("\"accessToken\":\"***\""), log);
        assertTrue(log.contains("\"username\":\"alice\""), log);
        assertFalse(log.contains("req-secret"), log);
        assertFalse(log.contains("req-token"), log);
        assertFalse(log.contains("resp-secret"), log);
    }

    @Test
    void masksSensitiveQueryParametersWithoutTouchingOthers() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(baseUrl + "/json?token=query-secret&name=alice&access_token=query-token-2"))
                .GET()
                .build();

        client(newLogging()).send(request, HttpResponse.BodyHandlers.ofString());

        String log = singleLog();
        assertTrue(log.contains("uri=" + baseUrl + "/json?token=***&name=alice&access_token=***"), log);
        assertFalse(log.contains("query-secret"), log);
        assertFalse(log.contains("query-token-2"), log);
    }

    @Test
    void masksHeadersOnlyWhenHeaderLoggingIsEnabled() throws Exception {
        FrameworkHttpProperties.Logging defaultLogging = newLogging();
        defaultLogging.setLogHeaders(false);
        client(defaultLogging).send(jsonGet("/json"), HttpResponse.BodyHandlers.ofString());

        String defaultLog = singleLog();
        assertFalse(defaultLog.contains("reqHeaders="), defaultLog);
        assertFalse(defaultLog.contains("header-secret"), defaultLog);
        assertFalse(defaultLog.contains("cookie-secret"), defaultLog);

        logAppender.list.clear();

        FrameworkHttpProperties.Logging headerLogging = newLogging();
        headerLogging.setLogHeaders(true);
        client(headerLogging).send(jsonGet("/json"), HttpResponse.BodyHandlers.ofString());

        String headerLog = singleLog();
        assertTrue(headerLog.contains("reqHeaders="), headerLog);
        assertTrue(headerLog.contains("Authorization=***"), headerLog);
        assertTrue(headerLog.contains("Cookie=***"), headerLog);
        assertTrue(headerLog.contains("set-cookie=***"), headerLog);
        assertFalse(headerLog.contains("header-secret"), headerLog);
        assertFalse(headerLog.contains("cookie-secret"), headerLog);
        assertFalse(headerLog.contains("resp-cookie-secret"), headerLog);
    }

    @Test
    void masksFormUrlEncodedRequestBodies() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/form"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "username=alice&password=form-secret&token=form-token", StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = client(newLogging()).send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals("username=alice&password=form-secret&token=form-token", lastFormRequestBody.get());
        assertTrue(response.body().contains("resp-form-secret"));
        String log = singleLog();
        assertTrue(log.contains("\"username\":\"alice\""), log);
        assertTrue(log.contains("\"password\":\"***\""), log);
        assertTrue(log.contains("\"token\":\"***\""), log);
        assertTrue(log.contains("\"refreshToken\":\"***\""), log);
        assertFalse(log.contains("form-secret"), log);
        assertFalse(log.contains("form-token"), log);
        assertFalse(log.contains("resp-form-secret"), log);
    }

    @Test
    void omitsBodiesOfNonStructuredContentTypes() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/text"))
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("plain-request-secret", StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = client(newLogging()).send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals("plain-response-secret", response.body());
        String log = singleLog();
        assertTrue(log.contains("reqBody=[content-type=text/plain, body not logged]"), log);
        assertTrue(log.contains("respBody=[content-type=text/plain; charset=utf-8, body not logged]"), log);
        assertFalse(log.contains("plain-request-secret"), log);
        assertFalse(log.contains("plain-response-secret"), log);
    }

    @Test
    void omitsOversizedJsonBodiesEntirely() throws Exception {
        FrameworkHttpProperties.Logging logging = newLogging();
        logging.setMaxBodyLength(64);
        SanitizedHttpClient client = client(logging);
        String requestJson = "{\"password\":\"req-large-secret\",\"padding\":\"" + "a".repeat(200) + "\"}";
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/large"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertTrue(response.body().contains("resp-large-secret"));
        String log = singleLog();
        assertTrue(log.contains("reqBody=[body too large: >64 bytes]"), log);
        assertTrue(log.contains("respBody=[body too large: >64 bytes]"), log);
        assertFalse(log.contains("req-large-secret"), log);
        assertFalse(log.contains("resp-large-secret"), log);
        assertFalse(log.contains("password"), log);
        assertFalse(log.contains("padding"), log);
    }

    @Test
    void reportsMalformedJsonWithoutRawContent() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/bad-json"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{bad-request-secret", StandardCharsets.UTF_8))
                .build();

        client(newLogging()).send(request, HttpResponse.BodyHandlers.ofString());

        String log = singleLog();
        assertTrue(log.contains("reqBody=[unparseable json, length="), log);
        assertTrue(log.contains("respBody=[unparseable json, length="), log);
        assertFalse(log.contains("bad-request-secret"), log);
        assertFalse(log.contains("bad-response-secret"), log);
    }

    @Test
    void sendAsyncLogsMaskedExchangeAndReturnsOriginalBody() throws Exception {
        String requestJson = "{\"username\":\"async-alice\",\"password\":\"async-secret\"}";
        HttpRequest request = jsonPost("/json", requestJson);

        HttpResponse<String> response = client(newLogging())
                .sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .get(5, TimeUnit.SECONDS);

        assertEquals(200, response.statusCode());
        assertEquals("{\"accessToken\":\"resp-secret\",\"username\":\"bob\"}", response.body());
        String log = singleLog();
        assertTrue(log.contains("http_call outcome=success"), log);
        assertTrue(log.contains("\"username\":\"async-alice\""), log);
        assertTrue(log.contains("\"password\":\"***\""), log);
        assertTrue(log.contains("\"accessToken\":\"***\""), log);
        assertFalse(log.contains("async-secret"), log);
        assertFalse(log.contains("resp-secret"), log);
    }

    @Test
    void failureKeepsExceptionAndOmitsRequestBodyAndQuerySecrets() throws Exception {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            unusedPort = socket.getLocalPort();
        }
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + unusedPort + "/unreachable?token=err-query-secret"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"password\":\"err-body-secret\"}", StandardCharsets.UTF_8))
                .timeout(Duration.ofSeconds(2))
                .build();

        IOException error = assertThrows(IOException.class,
                () -> client(newLogging()).send(request, HttpResponse.BodyHandlers.ofString()));

        assertNotNull(error);
        String log = singleLog();
        assertTrue(log.contains("http_call outcome=error"), log);
        assertTrue(log.contains("method=POST"), log);
        assertTrue(log.contains("token=***"), log);
        assertFalse(log.contains("err-query-secret"), log);
        assertFalse(log.contains("err-body-secret"), log);
    }

    @Test
    void bodyAndHeaderLoggingCanBeDisabled() throws Exception {
        FrameworkHttpProperties.Logging logging = newLogging();
        logging.setLogRequestBody(false);
        logging.setLogResponseBody(false);
        HttpRequest request = jsonPost("/json", "{\"password\":\"disabled-secret\"}");

        client(logging).send(request, HttpResponse.BodyHandlers.ofString());

        String log = singleLog();
        assertTrue(log.contains("reqBody=[disabled]"), log);
        assertTrue(log.contains("respBody=[disabled]"), log);
        assertFalse(log.contains("disabled-secret"), log);
        assertFalse(log.contains("resp-secret"), log);
    }

    @Test
    void marksEmptyRequestAndResponseBodies() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/empty")).GET().build();

        HttpResponse<String> response = client(newLogging()).send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(204, response.statusCode());
        String log = singleLog();
        assertTrue(log.contains("reqBody=[empty]"), log);
        assertTrue(log.contains("respBody=[empty]"), log);
    }

    @Test
    void capturesStreamingRequestBodyWithUnknownContentLength() throws Exception {
        String requestJson = "{\"username\":\"stream-alice\",\"password\":\"stream-secret\"}";
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/json"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(
                        () -> new ByteArrayInputStream(requestJson.getBytes(StandardCharsets.UTF_8))))
                .build();

        HttpResponse<String> response = client(newLogging())
                .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertEquals(requestJson, lastJsonRequestBody.get());
        String log = singleLog();
        assertTrue(log.contains("\"username\":\"stream-alice\""), log);
        assertTrue(log.contains("\"password\":\"***\""), log);
        assertFalse(log.contains("stream-secret"), log);
    }

    @Test
    void capturesBodyAtLimitAndDropsBodyOneByteOverLimit() throws Exception {
        String requestJson = "{\"username\":\"alice\",\"password\":\"limit-secret\"}";
        int bodyLength = requestJson.getBytes(StandardCharsets.UTF_8).length;

        FrameworkHttpProperties.Logging atLimit = newLogging();
        atLimit.setMaxBodyLength(bodyLength);
        client(atLimit).send(jsonPost("/json", requestJson), HttpResponse.BodyHandlers.ofString());
        String atLimitLog = singleLog();
        assertTrue(atLimitLog.contains("\"password\":\"***\""), atLimitLog);
        assertFalse(atLimitLog.contains("limit-secret"), atLimitLog);
        assertFalse(atLimitLog.contains("reqBody=[body too large"), atLimitLog);

        logAppender.list.clear();

        FrameworkHttpProperties.Logging overLimit = newLogging();
        overLimit.setMaxBodyLength(bodyLength - 1);
        client(overLimit).send(jsonPost("/json", requestJson), HttpResponse.BodyHandlers.ofString());
        String overLimitLog = singleLog();
        assertTrue(overLimitLog.contains("reqBody=[body too large: >" + (bodyLength - 1) + " bytes]"),
                overLimitLog);
        assertFalse(overLimitLog.contains("limit-secret"), overLimitLog);
    }

    @Test
    void capturesVendorJsonContentType() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/json"))
                .header("Content-Type", "application/problem+json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"password\":\"vendor-secret\",\"title\":\"problem\"}"))
                .build();

        client(newLogging()).send(request, HttpResponse.BodyHandlers.ofString());

        String log = singleLog();
        assertTrue(log.contains("\"password\":\"***\""), log);
        assertTrue(log.contains("\"title\":\"problem\""), log);
        assertFalse(log.contains("vendor-secret"), log);
    }

    @Test
    void maxBodyLengthIntegerMaxValueDoesNotOverflowCapture() throws Exception {
        FrameworkHttpProperties.Logging logging = newLogging();
        logging.setMaxBodyLength(Integer.MAX_VALUE);

        client(logging).send(jsonPost("/json", "{\"password\":\"max-int-secret\"}"),
                HttpResponse.BodyHandlers.ofString());

        String log = singleLog();
        assertTrue(log.contains("\"password\":\"***\""), log);
        assertFalse(log.contains("max-int-secret"), log);
        assertFalse(log.contains("body too large"), log);
    }

    @Test
    void sendAsyncFailureLogsSanitizedErrorSummary() throws Exception {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            unusedPort = socket.getLocalPort();
        }
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + unusedPort + "/unreachable?token=async-query-secret"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"password\":\"async-body-secret\"}", StandardCharsets.UTF_8))
                .timeout(Duration.ofSeconds(2))
                .build();

        ExecutionException error = assertThrows(ExecutionException.class,
                () -> client(newLogging()).sendAsync(request, HttpResponse.BodyHandlers.ofString())
                        .get(5, TimeUnit.SECONDS));

        assertNotNull(error.getCause());
        String log = singleLog();
        assertTrue(log.contains("http_call outcome=error"), log);
        assertTrue(log.contains("token=***"), log);
        assertFalse(log.contains("async-query-secret"), log);
        assertFalse(log.contains("async-body-secret"), log);
    }

    @Test
    void sendAsyncCancellationIsPropagatedToDelegateFuture() {
        CompletableFuture<HttpResponse<String>> delegateFuture = new CompletableFuture<>();
        SanitizedHttpClient client = new SanitizedHttpClient(
                new StubHttpClient(delegateFuture), sanitizer(), newLogging());

        CompletableFuture<HttpResponse<String>> future =
                client.sendAsync(jsonGet("/json"), HttpResponse.BodyHandlers.ofString());

        assertTrue(future.cancel(true));
        assertTrue(delegateFuture.isCancelled(), "取消返回的 Future 应传递到被包装的客户端");
    }

    @Test
    void failureMessageIsSanitizedBeforeLoggingAndExceptionIsPreserved() {
        String jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0."
                + "SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c";
        IOException failure = new IOException("connect failed: Authorization: Bearer bearer-secret-123456"
                + " password=raw-password-123 token=" + jwt);
        SanitizedHttpClient client = new SanitizedHttpClient(
                new StubHttpClient(failure), sanitizer(), newLogging());

        IOException thrown = assertThrows(IOException.class,
                () -> client.send(jsonGet("/json"), HttpResponse.BodyHandlers.ofString()));

        assertSame(failure, thrown);
        String log = singleLog();
        assertTrue(log.contains("http_call outcome=error"), log);
        assertTrue(log.contains("error=IOException: connect failed:"), log);
        assertTrue(log.contains("password=***"), log);
        assertFalse(log.contains("bearer-secret-123456"), log);
        assertFalse(log.contains("raw-password-123"), log);
        assertFalse(log.contains(jwt), log);
    }

    @Test
    void failureMessageIsSanitizedBeforeTruncation() {
        String longJwt = "eyJ" + "a".repeat(600) + ".eyJ" + "b".repeat(20) + "." + "c".repeat(20);
        IOException failure = new IOException(longJwt);
        SanitizedHttpClient client = new SanitizedHttpClient(
                new StubHttpClient(failure), sanitizer(), newLogging());

        assertThrows(IOException.class,
                () -> client.send(jsonGet("/json"), HttpResponse.BodyHandlers.ofString()));

        String log = singleLog();
        assertTrue(log.contains("error=IOException: ***"), log);
        assertFalse(log.contains("aaaaaaaaaa"), log);
        assertFalse(log.contains("...(truncated)"), log);
    }

    @Test
    void rejectsInvalidConstructionAndNullRequestArguments() {
        FrameworkHttpProperties.Logging invalid = new FrameworkHttpProperties.Logging() {
            @Override
            public int getMaxBodyLength() {
                return 0;
            }
        };
        assertThrows(IllegalArgumentException.class,
                () -> new SanitizedHttpClient(HttpUtils.newClient(), sanitizer(), invalid));
        assertThrows(IllegalArgumentException.class,
                () -> new FrameworkHttpProperties.Logging().setMaxBodyLength(0));
        assertThrows(NullPointerException.class,
                () -> new SanitizedHttpClient(null, sanitizer(), newLogging()));
        assertThrows(NullPointerException.class,
                () -> new SanitizedHttpClient(HttpUtils.newClient(), null, newLogging()));
        assertThrows(NullPointerException.class,
                () -> new SanitizedHttpClient(HttpUtils.newClient(), sanitizer(), null));

        SanitizedHttpClient client = client(newLogging());
        assertThrows(NullPointerException.class,
                () -> client.send(null, HttpResponse.BodyHandlers.ofString()));
        assertThrows(NullPointerException.class,
                () -> client.send(jsonGet("/json"), null));
        assertThrows(NullPointerException.class,
                () -> client.sendAsync(null, HttpResponse.BodyHandlers.ofString()));
        assertThrows(NullPointerException.class,
                () -> client.sendAsync(jsonGet("/json"), null));
    }

    // ---------------------------------------------------------------- helpers

    private SanitizedHttpClient client(FrameworkHttpProperties.Logging logging) {
        return new SanitizedHttpClient(HttpUtils.newClient(), sanitizer(), logging);
    }

    private LogSanitizer sanitizer() {
        return new LogSanitizer(new ObjectMapper(), 4096, Collections.emptyList());
    }

    private FrameworkHttpProperties.Logging newLogging() {
        FrameworkHttpProperties.Logging logging = new FrameworkHttpProperties.Logging();
        logging.setEnabled(true);
        return logging;
    }

    private HttpRequest jsonPost(String path, String json) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
    }

    private HttpRequest jsonGet(String path) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Authorization", "Bearer header-secret")
                .header("Cookie", "session=cookie-secret")
                .GET()
                .build();
    }

    private String singleLog() {
        List<String> logs = logAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
        assertEquals(1, logs.size(), "每次调用应恰好记录一条日志: " + logs);
        return logs.get(0);
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static final class StubHttpClient extends HttpClient {
        private final CompletableFuture<HttpResponse<String>> asyncResult;
        private final IOException sendFailure;

        StubHttpClient(CompletableFuture<HttpResponse<String>> asyncResult) {
            this(asyncResult, null);
        }

        StubHttpClient(IOException sendFailure) {
            this(null, sendFailure);
        }

        private StubHttpClient(CompletableFuture<HttpResponse<String>> asyncResult, IOException sendFailure) {
            this.asyncResult = asyncResult;
            this.sendFailure = sendFailure;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request,
                                                                HttpResponse.BodyHandler<T> responseBodyHandler) {
            return (CompletableFuture<HttpResponse<T>>) (CompletableFuture<?>) asyncResult;
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler,
                HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
            return sendAsync(request, responseBodyHandler);
        }

        @Override
        public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler)
                throws IOException {
            if (sendFailure != null) {
                throw sendFailure;
            }
            throw new UnsupportedOperationException("stub");
        }

        @Override
        public Optional<CookieHandler> cookieHandler() {
            return Optional.empty();
        }

        @Override
        public Optional<Duration> connectTimeout() {
            return Optional.empty();
        }

        @Override
        public Redirect followRedirects() {
            return Redirect.NEVER;
        }

        @Override
        public Optional<ProxySelector> proxy() {
            return Optional.empty();
        }

        @Override
        public SSLContext sslContext() {
            return null;
        }

        @Override
        public SSLParameters sslParameters() {
            return null;
        }

        @Override
        public Optional<Authenticator> authenticator() {
            return Optional.empty();
        }

        @Override
        public Version version() {
            return Version.HTTP_1_1;
        }

        @Override
        public Optional<Executor> executor() {
            return Optional.empty();
        }

        @Override
        public WebSocket.Builder newWebSocketBuilder() {
            throw new UnsupportedOperationException("stub");
        }
    }
}
