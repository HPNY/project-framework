package com.hpny.framework.core.util;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * 基于 {@link HashUtils} 的 HMAC-SHA256 请求签名流程：排序参数、构造规范串、签名与验签。
 *
 * <p>规范串格式（UTF-8）：</p>
 * <pre>
 * {大写 HTTP 方法}\n
 * {路径}\n
 * {按参数名自然序排序并 URL 编码的 k=v，以 &amp; 连接}\n
 * {timestamp}\n
 * {nonce}
 * </pre>
 *
 * <p>参数名与参数值使用 {@link URLEncoder}（UTF-8）编码，{@code null} 值按空字符串处理；
 * 方法、路径、时间戳、nonce 不允许包含 CR/LF，防止规范串注入。签名结果为小写十六进制的
 * HMAC-SHA256，验签使用 {@link HashUtils#constantTimeEquals(String, String)} 常量时间比较。
 * 密钥至少应为 32 字节随机值。</p>
 */
public final class RequestSignUtils {

    private RequestSignUtils() {
    }

    /**
     * 构造待签名的规范串。
     */
    public static String canonicalString(String method, String path, Map<String, String> params,
                                         String timestamp, String nonce) {
        Objects.requireNonNull(method, "method 不能为 null");
        Objects.requireNonNull(path, "path 不能为 null");
        Objects.requireNonNull(timestamp, "timestamp 不能为 null");
        Objects.requireNonNull(nonce, "nonce 不能为 null");
        rejectNewline(method, "method");
        rejectNewline(path, "path");
        rejectNewline(timestamp, "timestamp");
        rejectNewline(nonce, "nonce");

        StringBuilder canonical = new StringBuilder();
        canonical.append(method.toUpperCase(Locale.ROOT)).append('\n');
        canonical.append(path).append('\n');
        Map<String, String> sorted = new TreeMap<>();
        if (params != null) {
            for (Map.Entry<String, String> entry : params.entrySet()) {
                String key = Objects.requireNonNull(entry.getKey(), "params 的 key 不能为 null");
                rejectNewline(key, "params key");
                sorted.put(key, entry.getValue());
            }
        }
        boolean first = true;
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (!first) {
                canonical.append('&');
            }
            first = false;
            canonical.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
        }
        canonical.append('\n').append(timestamp).append('\n').append(nonce);
        return canonical.toString();
    }

    /**
     * 计算请求签名（小写十六进制 HMAC-SHA256）。
     */
    public static String sign(String method, String path, Map<String, String> params,
                              String timestamp, String nonce, String secret) {
        Objects.requireNonNull(secret, "secret 不能为 null");
        return HashUtils.hmacSha256Hex(canonicalString(method, path, params, timestamp, nonce), secret);
    }

    /**
     * 校验请求签名；{@code signature} 为 {@code null} 或空白时返回 {@code false}。
     */
    public static boolean verify(String method, String path, Map<String, String> params,
                                 String timestamp, String nonce, String secret, String signature) {
        if (signature == null || signature.isBlank()) {
            return false;
        }
        String expected = sign(method, path, params, timestamp, nonce, secret);
        return HashUtils.constantTimeEquals(expected, signature);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static void rejectNewline(String value, String name) {
        if (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
            throw new IllegalArgumentException(name + " 不能包含换行符");
        }
    }
}
