package com.hpny.framework.core.util;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 基于 JDK 自带 {@link HttpClient} 的 HTTP 调用工具。
 *
 * <p>定位是<b>薄封装</b>：只解决"每个业务方都要重复配置超时、重定向、线程池"的问题，
 * 不试图取代一个完整的 HTTP 客户端库。需要连接池调优、mTLS、压缩、拦截器链等能力时，
 * 直接用 {@link HttpClient} 的原生 API。</p>
 *
 * <h2>边界与默认值</h2>
 * <p>下列默认值都是<b>有意选得偏保守</b>的，理由写在各自常量上：</p>
 * <ul>
 *   <li>连接超时 3 秒——TCP+TLS 建连在正常网络下远小于此值，死了的对端快速失败比慢慢等更有利；</li>
 *   <li>请求超时 10 秒——覆盖绝大多数业务接口，又不会让线程被慢请求长期占住；</li>
 *   <li><b>不跟随重定向</b>——跟随会把 {@code Authorization} 等头带到另一个主机，也是 SSRF 的常见入口；</li>
 *   <li>默认<b>不重试</b>——重试必须显式调用 {@link #sendWithRetry}，且只允许幂等方法。</li>
 * </ul>
 *
 * <h2>重试的边界</h2>
 * <p>自动重试对<b>非幂等请求是危险的</b>：重试一次 POST 可能造成重复下单、重复扣款。
 * 因此 {@link #sendWithRetry} 只接受 {@code GET} / {@code HEAD} / {@code OPTIONS}，
 * 其余方法直接抛 {@link IllegalArgumentException}；只对传输层失败与
 * {@code 408 / 429 / 502 / 503 / 504} 重试，<b>不复重试 500</b>（通常是确定性缺陷，重试只会放大压力）。</p>
 *
 * <p>熔断<b>不在此处实现</b>：那是 resilience4j / Sentinel 这类库的职责。需要熔断时请自行包装，
 * 或通过 {@link #send(HttpClient, HttpRequest)} 传入自带熔断能力的客户端。</p>
 *
 * <h2>可观测性</h2>
 * <p>{@code framework-core} 不依赖任何日志框架，因此重试过程<b>不会</b>被记录。
 * 生产环境需要观察重试行为时，请在外层包装，或接入带指标的弹性库。</p>
 *
 * <h2>日志脱敏</h2>
 * <p>本类<b>不记录</b>任何请求或响应内容。若需要"请求/响应日志 + 脱敏"，
 * 在 {@code framework-spring-boot-starter} 侧结合 {@code LogSanitizer} 自行包装——
 * 这也符合 {@code core} 不依赖 Spring/Jackson 的定位。</p>
 */
public final class HttpUtils {

    /**
     * 默认连接超时：3 秒。
     *
     * <p>建连（TCP + TLS）在正常网络下远小于该值。选 3 秒而不是常见的 5 秒或 10 秒，
     * 是因为「对端已死」时快速失败能让调用方更早走降级，而不是长时间占住线程。</p>
     */
    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(3);

    /**
     * 默认请求超时（覆盖整个响应，含响应体读取）：10 秒。
     *
     * <p>足够覆盖绝大多数内部业务接口；超过该值仍不返回的调用，通常意味着下游已异常，
     * 继续等待只会耗尽线程池。</p>
     */
    public static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(10);

    /**
     * 默认最大尝试次数（含首次）：3 次。
     *
     * <p>再往上加只是在成倍放大对下游的压力，对恢复可用性的帮助有限。</p>
     */
    public static final int DEFAULT_MAX_RETRY_ATTEMPTS = 3;

    /**
     * 默认重试退避基数：200 毫秒。第 n 次重试前等待 {@code 基数 × 2^(n-1)}，并受上限约束。
     */
    public static final Duration DEFAULT_RETRY_BACKOFF = Duration.ofMillis(200);

    /** 单次退避的上限：5 秒，避免指数增长把线程长时间挂起。 */
    public static final Duration MAX_RETRY_BACKOFF = Duration.ofSeconds(5);

    /** 视为「可安全重试」的幂等方法。非幂等请求一律不允许自动重试。 */
    private static final Set<String> IDEMPOTENT_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    /** 可重试的状态码：请求超时、限流、以及典型的网关/上游瞬时故障。不含 500。 */
    private static final Set<Integer> RETRYABLE_STATUS_CODES = Set.of(408, 429, 502, 503, 504);

    private HttpUtils() {
    }

    /**
     * 用推荐默认值创建一个 {@link HttpClient}：连接超时 3 秒、不跟随重定向、优先 HTTP/2。
     *
     * <p>{@link HttpClient} 内部持有连接池与选择器线程，<b>应当复用而不是每次新建</b>。
     * 单例场景可直接用 {@link #defaultClient()}。</p>
     *
     * @return 配置好的客户端
     */
    public static HttpClient newClient() {
        return newClient(DEFAULT_CONNECT_TIMEOUT, false);
    }

    /**
     * 指定连接超时创建客户端，不跟随重定向。
     *
     * @param connectTimeout 连接超时，不能为 {@code null}
     * @return 配置好的客户端
     */
    public static HttpClient newClient(Duration connectTimeout) {
        return newClient(connectTimeout, false);
    }

    /**
     * 指定连接超时与是否跟随重定向创建客户端。
     *
     * <p>只有在明确知道后果时才应开启重定向（例如需要跟随 302 的第三方授权流程）。
     * 开启后 {@code Authorization} 等请求头会随重定向发往新的主机。</p>
     *
     * @param connectTimeout  连接超时，不能为 {@code null}
     * @param followRedirects 是否跟随重定向
     * @return 配置好的客户端
     */
    public static HttpClient newClient(Duration connectTimeout, boolean followRedirects) {
        Objects.requireNonNull(connectTimeout, "connectTimeout 不能为 null");
        return HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(followRedirects
                        ? HttpClient.Redirect.NORMAL
                        : HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_2)
                .build();
    }

    /**
     * 返回进程内共享的默认客户端（惰性创建，只创建一次）。
     *
     * <p>{@link HttpClient} 线程安全，因此可以安全地跨请求共享。它的生命周期与 JVM 一致，
     * 不需要也不应该手动关闭（JDK 17 的 {@code HttpClient} 没有 {@code close()}）。</p>
     *
     * @return 共享的默认客户端
     */
    public static HttpClient defaultClient() {
        return DefaultClientHolder.INSTANCE;
    }

    // ---------------------------------------------------------------- get / post 便捷方法

    /**
     * 用默认客户端与默认超时发起 GET。
     *
     * @param url 完整地址
     * @return 响应结果
     * @throws HttpTransportException 传输层失败
     */
    public static HttpResult get(String url) {
        return get(defaultClient(), url, DEFAULT_REQUEST_TIMEOUT);
    }

    /**
     * 用指定客户端与默认超时发起 GET。
     *
     * @param client 客户端，不能为 {@code null}
     * @param url    完整地址
     * @return 响应结果
     */
    public static HttpResult get(HttpClient client, String url) {
        return get(client, url, DEFAULT_REQUEST_TIMEOUT);
    }

    /**
     * 用指定客户端与请求超时发起 GET。
     *
     * @param client  客户端，不能为 {@code null}
     * @param url     完整地址
     * @param timeout 请求超时（覆盖整个响应），不能为 {@code null}
     * @return 响应结果
     */
    public static HttpResult get(HttpClient client, String url, Duration timeout) {
        HttpRequest request = HttpRequest.newBuilder(toUri(url))
                .timeout(requireTimeout(timeout))
                .header("Accept", "application/json")
                .GET()
                .build();
        return send(client, request);
    }

    /**
     * 用默认客户端向指定地址发送 JSON 请求体。
     *
     * @param url      完整地址
     * @param jsonBody JSON 文本
     * @return 响应结果
     */
    public static HttpResult postJson(String url, String jsonBody) {
        return postJson(defaultClient(), url, jsonBody, DEFAULT_REQUEST_TIMEOUT);
    }

    /**
     * 用指定客户端发送 JSON 请求体，并使用默认超时。
     *
     * @param client   客户端，不能为 {@code null}
     * @param url      完整地址
     * @param jsonBody JSON 文本
     * @return 响应结果
     */
    public static HttpResult postJson(HttpClient client, String url, String jsonBody) {
        return postJson(client, url, jsonBody, DEFAULT_REQUEST_TIMEOUT);
    }

    /**
     * 用指定客户端与请求超时发送 JSON 请求体。
     *
     * @param client   客户端，不能为 {@code null}
     * @param url      完整地址
     * @param jsonBody JSON 文本
     * @param timeout  请求超时，不能为 {@code null}
     * @return 响应结果
     */
    public static HttpResult postJson(HttpClient client, String url, String jsonBody, Duration timeout) {
        HttpRequest request = HttpRequest.newBuilder(toUri(url))
                .timeout(requireTimeout(timeout))
                .header("Content-Type", "application/json; charset=UTF-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();
        return send(client, request);
    }

    /**
     * 用默认客户端发送 {@code application/x-www-form-urlencoded} 表单。
     *
     * @param url  完整地址
     * @param form 表单字段，值为 {@code null} 时按 {@code ""} 处理
     * @return 响应结果
     */
    public static HttpResult postForm(String url, Map<String, String> form) {
        return postForm(defaultClient(), url, form, DEFAULT_REQUEST_TIMEOUT);
    }

    /**
     * 用指定客户端与请求超时发送表单。
     *
     * @param client  客户端，不能为 {@code null}
     * @param url     完整地址
     * @param form    表单字段，值为 {@code null} 时按 {@code ""} 处理
     * @param timeout 请求超时，不能为 {@code null}
     * @return 响应结果
     */
    public static HttpResult postForm(HttpClient client, String url, Map<String, String> form, Duration timeout) {
        HttpRequest request = HttpRequest.newBuilder(toUri(url))
                .timeout(requireTimeout(timeout))
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(encodeForm(form), StandardCharsets.UTF_8))
                .build();
        return send(client, request);
    }

    // ---------------------------------------------------------------- 通用发送

    /**
     * 发送任意请求。
     *
     * <p>HTTP 状态码不是 2xx 时<b>不会</b>抛异常，请通过 {@link HttpResult#isSuccess()} 判断。
     * 只有传输层失败（连不上、超时、被中断）才会抛 {@link HttpTransportException}。</p>
     *
     * @param client  客户端，不能为 {@code null}
     * @param request 请求，不能为 {@code null}
     * @return 响应结果
     * @throws HttpTransportException 传输层失败
     */
    public static HttpResult send(HttpClient client, HttpRequest request) {
        Objects.requireNonNull(client, "client 不能为 null");
        Objects.requireNonNull(request, "request 不能为 null");
        try {
            java.net.http.HttpResponse<String> response =
                    client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpResult(response.statusCode(), response.body(), response.headers());
        } catch (IOException ex) {
            throw new HttpTransportException(
                    "HTTP 请求失败: " + request.method() + " " + request.uri(),
                    request.method(), String.valueOf(request.uri()), ex);
        } catch (InterruptedException ex) {
            // 恢复中断标记，让上层能感知到「这次调用是被取消的」
            Thread.currentThread().interrupt();
            throw new HttpTransportException(
                    "HTTP 请求被中断: " + request.method() + " " + request.uri(),
                    request.method(), String.valueOf(request.uri()), ex);
        }
    }

    /**
     * 发起带重试的 GET。
     *
     * @param client      客户端，不能为 {@code null}
     * @param url         完整地址
     * @param timeout     请求超时，不能为 {@code null}
     * @param maxAttempts 最大尝试次数（含首次），必须大于等于 1
     * @return 最后一次的响应结果
     */
    public static HttpResult getWithRetry(HttpClient client, String url, Duration timeout, int maxAttempts) {
        HttpRequest request = HttpRequest.newBuilder(toUri(url))
                .timeout(requireTimeout(timeout))
                .header("Accept", "application/json")
                .GET()
                .build();
        return sendWithRetry(client, request, maxAttempts, DEFAULT_RETRY_BACKOFF);
    }

    /**
     * 发送请求并在可重试的失败上重试。
     *
     * <p><b>只允许幂等方法</b>（{@code GET} / {@code HEAD} / {@code OPTIONS}）。对 POST、PUT、
     * DELETE 等自动重试可能造成重复下单、重复扣款等副作用，因此会直接抛
     * {@link IllegalArgumentException}，而不是静默地只在幂等时重试。</p>
     *
     * <p>重试条件：传输层失败，或状态码为 {@code 408 / 429 / 502 / 503 / 504}。
     * {@code 500} 不重试——它通常是确定性缺陷，重试只会放大下游压力。</p>
     *
     * <p>退避策略为指数退避：第 n 次重试前等待 {@code backoff × 2^(n-1)}，单次上限
     * {@link #MAX_RETRY_BACKOFF}。重试过程<b>不会</b>被记录（core 无日志依赖）。</p>
     *
     * @param client      客户端，不能为 {@code null}
     * @param request     请求，不能为 {@code null}
     * @param maxAttempts 最大尝试次数（含首次），必须大于等于 1
     * @param backoff     退避基数，不能为 {@code null}
     * @return 最后一次的响应结果（全部失败时返回最后一次的结果或抛出最后一次的传输异常）
     * @throws IllegalArgumentException 请求方法非幂等，或参数不合法
     * @throws HttpTransportException   每一次尝试都发生传输层失败
     */
    public static HttpResult sendWithRetry(HttpClient client, HttpRequest request, int maxAttempts, Duration backoff) {
        Objects.requireNonNull(client, "client 不能为 null");
        Objects.requireNonNull(request, "request 不能为 null");
        Objects.requireNonNull(backoff, "backoff 不能为 null");
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts 必须大于等于 1，实际为 " + maxAttempts);
        }
        if (!IDEMPOTENT_METHODS.contains(request.method().toUpperCase(java.util.Locale.ROOT))) {
            throw new IllegalArgumentException(
                    "只允许对幂等方法重试（GET/HEAD/OPTIONS），实际为 " + request.method()
                            + "。非幂等请求自动重试会造成重复副作用，请改用 send() 自行控制");
        }
        HttpResult lastResult = null;
        HttpTransportException lastError = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpResult result = send(client, request);
                if (attempt == maxAttempts || !RETRYABLE_STATUS_CODES.contains(result.statusCode())) {
                    return result;
                }
                lastResult = result;
                lastError = null;
            } catch (HttpTransportException ex) {
                lastResult = null;
                lastError = ex;
                if (attempt == maxAttempts) {
                    throw ex;
                }
            }
            if (attempt < maxAttempts) {
                sleepBeforeRetry(backoff, attempt, request);
            }
        }
        // 理论上不可达：循环在最后一次尝试时必然 return 或 throw
        if (lastError != null) {
            throw lastError;
        }
        return lastResult;
    }

    private static void sleepBeforeRetry(Duration backoff, int attempt, HttpRequest request) {
        long shift = Math.min(attempt - 1, 10);
        long delayMillis = Math.min(backoff.toMillis() * (1L << shift), MAX_RETRY_BACKOFF.toMillis());
        if (delayMillis <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new HttpTransportException(
                    "重试等待被中断: " + request.method() + " " + request.uri(),
                    request.method(), String.valueOf(request.uri()), ex);
        }
    }

    private static URI toUri(String url) {
        Objects.requireNonNull(url, "url 不能为 null");
        return URI.create(url.trim());
    }

    private static Duration requireTimeout(Duration timeout) {
        return Objects.requireNonNull(timeout, "timeout 不能为 null");
    }

    private static String encodeForm(Map<String, String> form) {
        if (form == null || form.isEmpty()) {
            return "";
        }
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> entry : new LinkedHashMap<>(form).entrySet()) {
            if (body.length() > 0) {
                body.append('&');
            }
            body.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue() == null ? "" : entry.getValue(), StandardCharsets.UTF_8));
        }
        return body.toString();
    }

    /**
     * 惰性持有默认客户端：第一次调用 {@link #defaultClient()} 时才创建，避免类加载即建连。
     */
    private static final class DefaultClientHolder {
        private static final HttpClient INSTANCE = newClient();

        private DefaultClientHolder() {
        }
    }
}
