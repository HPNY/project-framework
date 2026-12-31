package com.hpny.framework.http;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Objects;

/**
 * HTTP 客户端配置，前缀 {@code framework.http}。
 *
 * <p>包含<b>客户端层面</b>的配置（连接超时、是否跟随重定向）以及可选的脱敏日志配置
 * （`framework.http.logging.*`，默认关闭）。请求超时、重试次数这类<b>每次调用</b>
 * 的参数不在配置里——把它们放进配置文件却不在调用处生效，会产生"我明明配了"的错觉。
 * 推荐的单次默认值以常量形式暴露在
 * {@link com.hpny.framework.core.util.HttpUtils} 上（{@code DEFAULT_REQUEST_TIMEOUT}、
 * {@code DEFAULT_MAX_RETRY_ATTEMPTS}、{@code DEFAULT_RETRY_BACKOFF}），需要时在调用处显式传入。</p>
 */
@ConfigurationProperties(prefix = "framework.http")
public class FrameworkHttpProperties {

    private Duration connectTimeout = com.hpny.framework.core.util.HttpUtils.DEFAULT_CONNECT_TIMEOUT;

    private boolean followRedirects = false;

    private final Logging logging = new Logging();

    /**
     * 建立连接的超时。
     *
     * <p>默认 3 秒：建连在正常网络下远小于该值，对端已死时快速失败更有利于调用方尽早降级。</p>
     *
     * @return 连接超时
     */
    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    /**
     * @param connectTimeout 连接超时，不能为 {@code null}
     */
    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = Objects.requireNonNull(connectTimeout, "connectTimeout 不能为 null");
    }

    /**
     * 是否跟随重定向，默认 {@code false}。
     *
     * <p>跟随重定向会把 {@code Authorization} 等请求头带到新的主机，也是 SSRF 的常见入口。
     * 只有在明确需要时（例如必须跟随 302 的第三方授权流程）才开启。</p>
     *
     * @return 是否跟随重定向
     */
    public boolean isFollowRedirects() {
        return followRedirects;
    }

    /**
     * @param followRedirects 是否跟随重定向
     */
    public void setFollowRedirects(boolean followRedirects) {
        this.followRedirects = followRedirects;
    }

    /**
     * 出站 HTTP 调用的脱敏日志配置，前缀 {@code framework.http.logging}。
     *
     * <p>默认关闭；开启后由 {@code SanitizedHttpClient} 记录每次调用尝试的方法、URI、耗时、状态码，
     * 并按 {@link com.hpny.framework.logging.LogSanitizer} 的规则对 query、请求头、请求体、响应体脱敏。
     * 仅覆盖通过注入的 {@code HttpClient} Bean 发起的调用。</p>
     */
    public Logging getLogging() {
        return logging;
    }

    /**
     * HTTP 调用日志配置。
     */
    public static class Logging {

        /** 是否启用出站 HTTP 调用的脱敏日志，默认关闭。 */
        private boolean enabled = false;

        /** 是否记录请求/响应头；默认关闭，开启后敏感头（Authorization、Cookie 等）整体替换为 {@code ***}。 */
        private boolean logHeaders = false;

        /** 是否记录请求体；只记录 JSON 与 form-urlencoded 类型，其它类型仅记录类型占位。 */
        private boolean logRequestBody = true;

        /** 是否记录响应体；只记录 JSON 与 form-urlencoded 类型，其它类型仅记录类型占位。 */
        private boolean logResponseBody = true;

        /**
         * 单个请求体/响应体允许捕获的最大字节数；超过时整体放弃记录 body（只记录超限占位），
         * 避免先截断再脱敏导致敏感字段泄漏。必须大于 0。
         */
        private int maxBodyLength = 2048;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public boolean isLogHeaders() {
            return logHeaders;
        }

        public void setLogHeaders(boolean logHeaders) {
            this.logHeaders = logHeaders;
        }

        public boolean isLogRequestBody() {
            return logRequestBody;
        }

        public void setLogRequestBody(boolean logRequestBody) {
            this.logRequestBody = logRequestBody;
        }

        public boolean isLogResponseBody() {
            return logResponseBody;
        }

        public void setLogResponseBody(boolean logResponseBody) {
            this.logResponseBody = logResponseBody;
        }

        public int getMaxBodyLength() {
            return maxBodyLength;
        }

        public void setMaxBodyLength(int maxBodyLength) {
            if (maxBodyLength <= 0) {
                throw new IllegalArgumentException("max-body-length 必须大于 0");
            }
            this.maxBodyLength = maxBodyLength;
        }
    }
}
