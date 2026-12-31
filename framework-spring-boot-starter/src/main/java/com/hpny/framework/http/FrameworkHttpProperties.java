package com.hpny.framework.http;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Objects;

/**
 * HTTP 客户端配置，前缀 {@code framework.http}。
 *
 * <p>只包含<b>客户端层面</b>、且确实会生效的两项配置。请求超时、重试次数这类<b>每次调用</b>
 * 的参数不在配置里——把它们放进配置文件却不在调用处生效，会产生"我明明配了"的错觉。
 * 推荐的单次默认值以常量形式暴露在
 * {@link com.hpny.framework.core.util.HttpUtils} 上（{@code DEFAULT_REQUEST_TIMEOUT}、
 * {@code DEFAULT_MAX_RETRY_ATTEMPTS}、{@code DEFAULT_RETRY_BACKOFF}），需要时在调用处显式传入。</p>
 */
@ConfigurationProperties(prefix = "framework.http")
public class FrameworkHttpProperties {

    private Duration connectTimeout = com.hpny.framework.core.util.HttpUtils.DEFAULT_CONNECT_TIMEOUT;

    private boolean followRedirects = false;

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
}
