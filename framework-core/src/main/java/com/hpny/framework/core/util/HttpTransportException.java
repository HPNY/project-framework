package com.hpny.framework.core.util;

import java.util.Objects;

/**
 * HTTP 调用在<b>传输层</b>失败，而不是拿到了一个错误状态码。
 *
 * <p>典型原因：DNS 解析失败、连接被拒绝、TLS 握手失败、读写超时、请求被中断。
 * 与「服务端返回 4xx/5xx」严格区分——后者不会抛异常，而是通过 {@link HttpResult#isSuccess()}
 * 体现，因为错误响应体本身往往是有价值的排查信息。</p>
 */
public class HttpTransportException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String method;
    private final String uri;

    /**
     * @param message 失败说明
     * @param method  请求方法，可为 {@code null}
     * @param uri     请求地址，可为 {@code null}
     * @param cause   原始异常，可为 {@code null}
     */
    public HttpTransportException(String message, String method, String uri, Throwable cause) {
        super(message, cause);
        this.method = method;
        this.uri = uri;
    }

    /**
     * @return 请求方法；未知时为 {@code "-"}
     */
    public String getMethod() {
        return method == null ? "-" : method;
    }

    /**
     * @return 请求地址；未知时为 {@code "-"}
     */
    public String getUri() {
        return Objects.toString(uri, "-");
    }
}
