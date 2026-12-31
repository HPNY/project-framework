package com.hpny.framework.core.util;

import java.net.http.HttpHeaders;
import java.util.Objects;
import java.util.Optional;

/**
 * 一次 HTTP 调用的结果。
 *
 * <p>只承载<b>文本</b>响应体：{@code body} 由 {@code BodyHandlers.ofString()} 解码，
 * 字符集取响应 {@code Content-Type} 中声明的值，未声明时按 UTF-8。需要处理二进制响应
 * （文件下载、图片）请直接使用 {@link java.net.http.HttpClient} 的原生 API。</p>
 *
 * <p><b>非 2xx 不是异常</b>。HTTP 4xx/5xx 是合法响应，且往往带有可供排查的响应体
 * （错误码、traceId、网关返回的提示）。是否视为失败由调用方通过 {@link #isSuccess()} 判断，
 * 这样既能读错误体，也不会让「业务失败」和「网络失败」混为一谈——后者才会抛
 * {@link HttpTransportException}。</p>
 *
 * @param statusCode HTTP 状态码
 * @param body       响应体文本；服务端没有响应体时为 {@code ""}
 * @param headers    响应头
 */
public record HttpResult(int statusCode, String body, HttpHeaders headers) {

    /**
     * 防御性归一化：响应体为 {@code null} 时统一为 {@code ""}，响应头不允许为 {@code null}。
     */
    public HttpResult {
        Objects.requireNonNull(headers, "headers 不能为 null");
        body = body == null ? "" : body;
    }

    /**
     * 是否为 2xx。
     *
     * @return 状态码在 200–299 之间返回 {@code true}
     */
    public boolean isSuccess() {
        return statusCode >= 200 && statusCode < 300;
    }

    /**
     * 取第一个同名响应头。
     *
     * @param name 响应头名称，大小写不敏感
     * @return 头值；不存在时为空
     */
    public Optional<String> header(String name) {
        Objects.requireNonNull(name, "name 不能为 null");
        return headers.firstValue(name);
    }
}
