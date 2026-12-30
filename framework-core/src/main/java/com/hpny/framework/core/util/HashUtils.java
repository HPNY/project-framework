package com.hpny.framework.core.util;

import org.bouncycastle.crypto.digests.SM3Digest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;

/**
 * 摘要与消息认证码工具。
 *
 * <p>提供 SHA-256 / SHA-512 / HMAC-SHA256 与国密 SM3。有意<b>不提供 MD5</b>：
 * 它已不适合用于完整性校验，更不能用于口令存储。</p>
 *
 * <p><b>禁止用于口令存储</b>：本类的摘要都是无盐、单轮、高速摘要，无法抵抗离线暴力破解。
 * 口令哈希必须使用加盐慢哈希（Argon2id / scrypt / PBKDF2 / BCrypt）。本类只适用于
 * 完整性校验、内容去重、HMAC 签名与摘要指纹。</p>
 */
public final class HashUtils {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private HashUtils() {
    }

    public static String sha256Hex(String text) {
        return sha256Hex(require(text, "text").getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(byte[] data) {
        Objects.requireNonNull(data, "data 不能为 null");
        return toHex(digest("SHA-256", data));
    }

    public static String sha512Hex(String text) {
        return toHex(digest("SHA-512", require(text, "text").getBytes(StandardCharsets.UTF_8)));
    }

    public static String sm3Hex(String text) {
        byte[] data = require(text, "text").getBytes(StandardCharsets.UTF_8);
        SM3Digest digest = new SM3Digest();
        digest.update(data, 0, data.length);
        byte[] output = new byte[digest.getDigestSize()];
        digest.doFinal(output, 0);
        return toHex(output);
    }

    /**
     * 使用 UTF-8 编码的密钥计算 HMAC-SHA256（十六进制小写）。
     */
    public static String hmacSha256Hex(String text, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(require(secret, "secret").getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return toHex(mac.doFinal(require(text, "text").getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("当前 JVM 不支持 HmacSHA256", ex);
        }
    }

    /**
     * 常量时间字符串比较，适合比较签名或摘要；任一参数为 null 返回 false。
     */
    public static boolean constantTimeEquals(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        return MessageDigest.isEqual(
                left.getBytes(StandardCharsets.UTF_8),
                right.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] digest(String algorithm, byte[] data) {
        try {
            return MessageDigest.getInstance(algorithm).digest(data);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("当前 JVM 不支持摘要算法: " + algorithm, ex);
        }
    }

    private static String toHex(byte[] bytes) {
        char[] chars = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xFF;
            chars[i * 2] = HEX[value >>> 4];
            chars[i * 2 + 1] = HEX[value & 0x0F];
        }
        return new String(chars);
    }

    private static String require(String value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " 不能为 null");
        }
        return value;
    }
}
