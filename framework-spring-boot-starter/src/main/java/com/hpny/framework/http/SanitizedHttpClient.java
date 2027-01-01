package com.hpny.framework.http;

import com.hpny.framework.logging.LogSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

/**
 * 记录脱敏后的出站 HTTP 请求/响应日志的 {@link HttpClient} 装饰器。
 *
 * <p>通过包装 {@link HttpRequest.BodyPublisher} 与 {@link HttpResponse.BodySubscriber} 旁路捕获
 * 请求体/响应体，不消费、不修改调用方实际发送或接收的数据，同步与异步调用都生效。</p>
 *
 * <p><b>安全规则</b>：</p>
 * <ul>
 *   <li>只捕获并记录 {@code application/json}（含 {@code +json}）与
 *       {@code application/x-www-form-urlencoded} 类型的 body；其它类型只记录 Content-Type 与长度占位；</li>
 *   <li>超过 {@code max-body-length} 的 body 整体放弃记录，绝不“先截断再脱敏”；</li>
 *   <li>JSON 解析失败时只记录占位符，不输出原文；</li>
 *   <li>URI query 按参数名脱敏；请求/响应头默认不记录，开启后敏感头整体替换为 {@code ***}；</li>
 *   <li>日志构建过程中的任何异常都不会影响业务调用或原始响应。</li>
 * </ul>
 *
 * <p>仅覆盖通过本 Bean 发起的调用；{@code HttpUtils} 不传 client 的重载内部使用独立默认客户端，
 * 不经过这里，需要日志时请使用带 {@code HttpClient} 参数的重载。</p>
 */
public class SanitizedHttpClient extends HttpClient {

    private static final Logger log = LoggerFactory.getLogger(SanitizedHttpClient.class);

    private static final int MAX_URI_LENGTH = 512;
    private static final int MAX_HEADER_VALUE_LENGTH = 128;
    private static final int MAX_HEADERS_LENGTH = 1024;
    private static final int MAX_ERROR_LENGTH = 500;

    private static final String BODY_DISABLED = "[disabled]";
    private static final String BODY_EMPTY = "[empty]";
    private static final String BODY_CAPTURE_UNAVAILABLE = "[body capture unavailable]";

    /** Cookie 头不在通用敏感字段列表里，单独按敏感头处理。 */
    private static final Set<String> SENSITIVE_HEADER_NAMES = Set.of("cookie", "set-cookie");

    private enum BodyKind {
        JSON, FORM, OTHER
    }

    private final HttpClient delegate;
    private final LogSanitizer sanitizer;
    private final boolean logHeaders;
    private final boolean logRequestBody;
    private final boolean logResponseBody;
    private final int maxBodyLength;

    public SanitizedHttpClient(HttpClient delegate, LogSanitizer sanitizer,
                               FrameworkHttpProperties.Logging logging) {
        this.delegate = Objects.requireNonNull(delegate, "delegate 不能为 null");
        this.sanitizer = Objects.requireNonNull(sanitizer, "sanitizer 不能为 null");
        Objects.requireNonNull(logging, "logging 不能为 null");
        if (logging.getMaxBodyLength() <= 0) {
            throw new IllegalArgumentException("maxBodyLength 必须大于 0");
        }
        this.logHeaders = logging.isLogHeaders();
        this.logRequestBody = logging.isLogRequestBody();
        this.logResponseBody = logging.isLogResponseBody();
        this.maxBodyLength = logging.getMaxBodyLength();
    }

    @Override
    public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> responseBodyHandler)
            throws IOException, InterruptedException {
        Objects.requireNonNull(request, "request 不能为 null");
        Objects.requireNonNull(responseBodyHandler, "responseBodyHandler 不能为 null");
        long startNanos = System.nanoTime();
        ExchangeCapture capture = new ExchangeCapture(maxBodyLength);
        HttpRequest outgoing = prepareRequest(request, capture);
        HttpResponse.BodyHandler<T> wrappedHandler = wrapHandler(responseBodyHandler, capture);
        try {
            HttpResponse<T> response = delegate.send(outgoing, wrappedHandler);
            logSuccess(startNanos, request, response, capture);
            return response;
        } catch (IOException | InterruptedException | RuntimeException ex) {
            logFailure(startNanos, request, ex);
            throw ex;
        }
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request,
                                                             HttpResponse.BodyHandler<T> responseBodyHandler) {
        return sendAsync(request, responseBodyHandler, null);
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request,
                                                             HttpResponse.BodyHandler<T> responseBodyHandler,
                                                             HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
        Objects.requireNonNull(request, "request 不能为 null");
        Objects.requireNonNull(responseBodyHandler, "responseBodyHandler 不能为 null");
        long startNanos = System.nanoTime();
        ExchangeCapture capture = new ExchangeCapture(maxBodyLength);
        HttpRequest outgoing = prepareRequest(request, capture);
        HttpResponse.BodyHandler<T> wrappedHandler = wrapHandler(responseBodyHandler, capture);
        CompletableFuture<HttpResponse<T>> future = pushPromiseHandler == null
                ? delegate.sendAsync(outgoing, wrappedHandler)
                : delegate.sendAsync(outgoing, wrappedHandler, pushPromiseHandler);
        CompletableFuture<HttpResponse<T>> result = future.whenComplete((response, error) -> {
            if (error != null) {
                logFailure(startNanos, request, error);
            } else {
                logSuccess(startNanos, request, response, capture);
            }
        });
        // 保留「日志写完后调用方 Future 才完成」的顺序，同时把调用方的取消传递到底层请求
        result.whenComplete((response, error) -> {
            if (result.isCancelled()) {
                future.cancel(true);
            }
        });
        return result;
    }

    // ---------------------------------------------------------------- 委托方法

    @Override
    public Optional<CookieHandler> cookieHandler() {
        return delegate.cookieHandler();
    }

    @Override
    public Optional<Duration> connectTimeout() {
        return delegate.connectTimeout();
    }

    @Override
    public Redirect followRedirects() {
        return delegate.followRedirects();
    }

    @Override
    public Optional<ProxySelector> proxy() {
        return delegate.proxy();
    }

    @Override
    public SSLContext sslContext() {
        return delegate.sslContext();
    }

    @Override
    public SSLParameters sslParameters() {
        return delegate.sslParameters();
    }

    @Override
    public Optional<Executor> executor() {
        return delegate.executor();
    }

    @Override
    public Version version() {
        return delegate.version();
    }

    @Override
    public WebSocket.Builder newWebSocketBuilder() {
        return delegate.newWebSocketBuilder();
    }

    public Optional<Authenticator> authenticator() {
        // 该方法在较新的 Java 17 补丁版本与 Java 21 中才出现在 HttpClient 上，
        // 用反射调用代理对象可同时兼容较旧的 Java 17 与 Java 21。
        try {
            Object value = HttpClient.class.getMethod("authenticator").invoke(delegate);
            if (value instanceof Optional<?> optional
                    && optional.isPresent()
                    && optional.get() instanceof Authenticator authenticator) {
                return Optional.of(authenticator);
            }
            return Optional.empty();
        } catch (NoSuchMethodException ex) {
            return Optional.empty();
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("调用 HttpClient.authenticator 失败", ex);
        }
    }

    /** JDK 21 新增；Java 17 编译时不加 {@code @Override}，Java 21 运行时覆盖基类默认实现。 */
    public void shutdown() {
        try {
            HttpClient.class.getMethod("shutdown").invoke(delegate);
        } catch (NoSuchMethodException ignored) {
            // Java 17 没有该方法
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("调用 HttpClient.shutdown 失败", ex);
        }
    }

    /** JDK 21 新增。 */
    public void shutdownNow() {
        try {
            HttpClient.class.getMethod("shutdownNow").invoke(delegate);
        } catch (NoSuchMethodException ignored) {
            // Java 17 没有该方法
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("调用 HttpClient.shutdownNow 失败", ex);
        }
    }

    /** JDK 21 新增。 */
    public boolean awaitTermination(Duration duration) throws InterruptedException {
        Objects.requireNonNull(duration, "duration 不能为 null");
        try {
            return (Boolean) HttpClient.class.getMethod("awaitTermination", Duration.class)
                    .invoke(delegate, duration);
        } catch (NoSuchMethodException ex) {
            return true;
        } catch (java.lang.reflect.InvocationTargetException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof InterruptedException interrupted) {
                throw interrupted;
            }
            throw new IllegalStateException("调用 HttpClient.awaitTermination 失败", cause);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("调用 HttpClient.awaitTermination 失败", ex);
        }
    }

    /** JDK 21 新增。 */
    public boolean isTerminated() {
        try {
            return (Boolean) HttpClient.class.getMethod("isTerminated").invoke(delegate);
        } catch (NoSuchMethodException ex) {
            return false;
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("调用 HttpClient.isTerminated 失败", ex);
        }
    }

    /** JDK 21 的 {@code HttpClient} 实现了 {@link AutoCloseable}；Java 17 上没有可调用的 close。 */
    public void close() {
        if (delegate instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (Exception ex) {
                throw new IllegalStateException("关闭 HttpClient 失败", ex);
            }
        }
    }

    // ---------------------------------------------------------------- 请求/响应捕获

    private HttpRequest prepareRequest(HttpRequest request, ExchangeCapture capture) {
        if (!logRequestBody) {
            capture.requestDescription = BODY_DISABLED;
            return request;
        }
        Optional<HttpRequest.BodyPublisher> publisher = request.bodyPublisher();
        if (publisher.isEmpty() || publisher.get().contentLength() == 0) {
            capture.requestDescription = BODY_EMPTY;
            return request;
        }
        String contentType = request.headers().firstValue("Content-Type").orElse("");
        capture.requestContentType = contentType;
        BodyKind kind = bodyKind(contentType);
        capture.requestKind = kind;
        if (kind == BodyKind.OTHER) {
            return request;
        }
        long contentLength = publisher.get().contentLength();
        if (contentLength > maxBodyLength) {
            capture.requestTooLarge = true;
            return request;
        }
        try {
            HttpRequest.BodyPublisher tee = new TeeBodyPublisher(publisher.get(), capture.requestCapture);
            return HttpRequest.newBuilder(request, (name, value) -> true)
                    .method(request.method(), tee)
                    .build();
        } catch (RuntimeException ex) {
            // 记录日志不能导致发出的请求被替换或失败
            capture.requestCaptureFailed = true;
            return request;
        }
    }

    private <T> HttpResponse.BodyHandler<T> wrapHandler(HttpResponse.BodyHandler<T> delegateHandler,
                                                         ExchangeCapture capture) {
        return responseInfo -> {
            HttpResponse.BodySubscriber<T> subscriber = delegateHandler.apply(responseInfo);
            if (!logResponseBody) {
                capture.responseDescription = BODY_DISABLED;
                return subscriber;
            }
            String contentType = responseInfo.headers().firstValue("Content-Type").orElse("");
            capture.responseContentType = contentType;
            BodyKind kind = bodyKind(contentType);
            capture.responseKind = kind;
            if (kind == BodyKind.OTHER) {
                return subscriber;
            }
            return new TeeBodySubscriber<>(subscriber, capture.responseCapture);
        };
    }

    private static BodyKind bodyKind(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return BodyKind.OTHER;
        }
        String mediaType = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if ("application/json".equals(mediaType) || mediaType.endsWith("+json")) {
            return BodyKind.JSON;
        }
        if ("application/x-www-form-urlencoded".equals(mediaType)) {
            return BodyKind.FORM;
        }
        return BodyKind.OTHER;
    }

    // ---------------------------------------------------------------- 日志

    private <T> void logSuccess(long startNanos, HttpRequest request, HttpResponse<T> response,
                                ExchangeCapture capture) {
        try {
            if (!log.isInfoEnabled() || response == null) {
                return;
            }
            String headersPart = logHeaders
                    ? " reqHeaders=" + formatHeaders(request.headers())
                            + " respHeaders=" + formatHeaders(response.headers())
                    : "";
            // 4xx/5xx 同样走本方法（传输成功但业务失败）：outcome 必须反映真实结果，
            // 否则基于 outcome= 的告警与统计会把失败请求算成成功。
            int status = response.statusCode();
            String outcome = status >= 400 ? "http_error" : "success";
            String message = "http_call outcome=" + outcome
                    + " method={} uri={} elapsedMs={} status={}{} reqBody={} respBody={}";
            if (status >= 400) {
                log.warn(message, safeText(request.method()), sanitizeUri(request.uri()), elapsedMillis(startNanos),
                        status, headersPart, describeRequest(capture), describeResponse(capture, response));
            } else {
                log.info(message, safeText(request.method()), sanitizeUri(request.uri()), elapsedMillis(startNanos),
                        status, headersPart, describeRequest(capture), describeResponse(capture, response));
            }
        } catch (Throwable ex) {
            log.debug("记录 HTTP 成功日志失败: {}", ex.toString());
        }
    }

    private void logFailure(long startNanos, HttpRequest request, Throwable error) {
        try {
            if (!log.isWarnEnabled()) {
                return;
            }
            Throwable cause = unwrap(error);
            String message = cause.getMessage() == null ? "" : cause.getMessage();
            String summary = cause.getClass().getSimpleName() + ": "
                    + truncate(safeText(sanitizer.sanitizeText(message)), MAX_ERROR_LENGTH);
            log.warn("http_call outcome=error method={} uri={} elapsedMs={} error={}",
                    safeText(request.method()), sanitizeUri(request.uri()), elapsedMillis(startNanos), summary);
        } catch (Throwable ex) {
            log.debug("记录 HTTP 错误日志失败: {}", ex.toString());
        }
    }

    private String describeRequest(ExchangeCapture capture) {
        if (capture.requestDescription != null) {
            return capture.requestDescription;
        }
        if (capture.requestCaptureFailed) {
            return BODY_CAPTURE_UNAVAILABLE;
        }
        if (capture.requestTooLarge) {
            return tooLargeText();
        }
        if (capture.requestKind == BodyKind.OTHER) {
            return bodyNotLogged(capture.requestContentType);
        }
        if (capture.requestCapture.isEmpty()) {
            return BODY_EMPTY;
        }
        String body = capture.requestCapture.text();
        return capture.requestKind == BodyKind.JSON
                ? sanitizer.sanitizeJson(body)
                : sanitizer.sanitizeForm(body);
    }

    private String describeResponse(ExchangeCapture capture, HttpResponse<?> response) {
        if (capture.responseDescription != null) {
            return capture.responseDescription;
        }
        if (capture.responseCaptureFailed) {
            return BODY_CAPTURE_UNAVAILABLE;
        }
        if (capture.responseCapture.isTooLarge()) {
            return tooLargeText();
        }
        if (capture.responseKind == BodyKind.OTHER) {
            if (isEmptyBody(response)) {
                return BODY_EMPTY;
            }
            return bodyNotLogged(capture.responseContentType);
        }
        if (capture.responseCapture.isEmpty()) {
            return BODY_EMPTY;
        }
        String body = capture.responseCapture.text();
        return capture.responseKind == BodyKind.JSON
                ? sanitizer.sanitizeJson(body)
                : sanitizer.sanitizeForm(body);
    }

    private String tooLargeText() {
        return "[body too large: >" + maxBodyLength + " bytes]";
    }

    private static String bodyNotLogged(String contentType) {
        String type = contentType == null || contentType.isBlank()
                ? "unknown"
                : truncate(safeText(contentType), MAX_HEADER_VALUE_LENGTH);
        return "[content-type=" + type + ", body not logged]";
    }

    private static boolean isEmptyBody(HttpResponse<?> response) {
        int status = response.statusCode();
        if (status == 204 || status == 304) {
            return true;
        }
        return response.headers().firstValue("Content-Length").map("0"::equals).orElse(false);
    }

    private String sanitizeUri(URI uri) {
        if (uri == null) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        if (uri.getScheme() != null) {
            result.append(uri.getScheme()).append("://");
        }
        String authority = uri.getRawAuthority();
        if (authority != null) {
            // 去掉 userInfo，避免 URL 中的用户名/密码进入日志
            int at = authority.lastIndexOf('@');
            result.append(at >= 0 ? authority.substring(at + 1) : authority);
        }
        if (uri.getRawPath() != null) {
            result.append(uri.getRawPath());
        }
        String query = uri.getRawQuery();
        if (query != null && !query.isEmpty()) {
            result.append('?').append(sanitizer.sanitizeQuery(query));
        }
        return truncate(safeText(result.toString()), MAX_URI_LENGTH);
    }

    private String formatHeaders(HttpHeaders headers) {
        StringBuilder result = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, List<String>> entry : headers.map().entrySet()) {
            if (!first) {
                result.append(", ");
            }
            first = false;
            String name = safeText(entry.getKey());
            String value;
            if (isSensitiveHeader(name)) {
                value = "***";
            } else {
                // 非敏感头的值也可能带凭据：Referer/Location 常含 access_token、code、预签名参数，
                // 先经 sanitizeText 做高置信度模式脱敏，再清洗换行并截断。
                value = truncate(safeText(sanitizer.sanitizeText(String.join(",", entry.getValue()))),
                        MAX_HEADER_VALUE_LENGTH);
            }
            result.append(name).append('=').append(value);
        }
        result.append('}');
        return truncate(result.toString(), MAX_HEADERS_LENGTH);
    }

    private boolean isSensitiveHeader(String name) {
        return sanitizer.isSensitiveKey(name)
                || SENSITIVE_HEADER_NAMES.contains(name.toLowerCase(Locale.ROOT));
    }

    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while ((current instanceof CompletionException || current instanceof ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static long elapsedMillis(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }

    private static String safeText(String text) {
        if (text == null) {
            return "";
        }
        return text.replace('\r', '_').replace('\n', '_').replace('\t', ' ');
    }

    private static String truncate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "...(truncated)";
    }

    // ---------------------------------------------------------------- 内部载体

    private static final class ExchangeCapture {
        final BodyCapture requestCapture;
        final BodyCapture responseCapture;
        BodyKind requestKind = BodyKind.OTHER;
        BodyKind responseKind = BodyKind.OTHER;
        String requestContentType = "";
        String responseContentType = "";
        String requestDescription;
        String responseDescription;
        boolean requestTooLarge;
        boolean requestCaptureFailed;
        boolean responseCaptureFailed;

        ExchangeCapture(int maxBodyLength) {
            this.requestCapture = new BodyCapture(maxBodyLength);
            this.responseCapture = new BodyCapture(maxBodyLength);
        }
    }

    /**
     * 有上限的字节捕获器：超过 {@code limit} 后只标记 tooLarge，不再继续占用内存。
     */
    private static final class BodyCapture {
        private final int limit;
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private boolean tooLarge;

        BodyCapture(int limit) {
            this.limit = limit;
        }

        synchronized void append(ByteBuffer buffer) {
            if (tooLarge) {
                return;
            }
            ByteBuffer copy = buffer.duplicate();
            while (copy.hasRemaining()) {
                long room = (long) limit + 1 - out.size();
                if (room <= 0) {
                    tooLarge = true;
                    return;
                }
                int length = (int) Math.min(room, copy.remaining());
                byte[] bytes = new byte[length];
                copy.get(bytes);
                out.write(bytes, 0, length);
            }
            if (out.size() > limit) {
                tooLarge = true;
            }
        }

        synchronized boolean isTooLarge() {
            return tooLarge;
        }

        synchronized boolean isEmpty() {
            return out.size() == 0;
        }

        synchronized String text() {
            return out.toString(StandardCharsets.UTF_8);
        }
    }

    /** 旁路捕获请求体字节，不修改传给下游的 ByteBuffer。 */
    private static final class TeeBodyPublisher implements HttpRequest.BodyPublisher {
        private final HttpRequest.BodyPublisher delegate;
        private final BodyCapture capture;

        TeeBodyPublisher(HttpRequest.BodyPublisher delegate, BodyCapture capture) {
            this.delegate = delegate;
            this.capture = capture;
        }

        @Override
        public long contentLength() {
            return delegate.contentLength();
        }

        @Override
        public void subscribe(Flow.Subscriber<? super ByteBuffer> subscriber) {
            Objects.requireNonNull(subscriber, "subscriber 不能为 null");
            delegate.subscribe(new Flow.Subscriber<ByteBuffer>() {
                @Override
                public void onSubscribe(Flow.Subscription subscription) {
                    subscriber.onSubscribe(subscription);
                }

                @Override
                public void onNext(ByteBuffer item) {
                    try {
                        capture.append(item);
                    } catch (RuntimeException ignored) {
                        // 捕获失败不影响原始数据传递
                    }
                    subscriber.onNext(item);
                }

                @Override
                public void onError(Throwable throwable) {
                    subscriber.onError(throwable);
                }

                @Override
                public void onComplete() {
                    subscriber.onComplete();
                }
            });
        }
    }

    /** 旁路捕获响应体字节，不修改传给原始 BodySubscriber 的 ByteBuffer 列表。 */
    private static final class TeeBodySubscriber<T> implements HttpResponse.BodySubscriber<T> {
        private final HttpResponse.BodySubscriber<T> delegate;
        private final BodyCapture capture;

        TeeBodySubscriber(HttpResponse.BodySubscriber<T> delegate, BodyCapture capture) {
            this.delegate = delegate;
            this.capture = capture;
        }

        @Override
        public CompletionStage<T> getBody() {
            return delegate.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            delegate.onSubscribe(subscription);
        }

        @Override
        public void onNext(List<ByteBuffer> item) {
            try {
                for (ByteBuffer buffer : item) {
                    capture.append(buffer);
                }
            } catch (RuntimeException ignored) {
                // 捕获失败不影响原始数据传递
            }
            delegate.onNext(item);
        }

        @Override
        public void onError(Throwable throwable) {
            delegate.onError(throwable);
        }

        @Override
        public void onComplete() {
            delegate.onComplete();
        }
    }
}
