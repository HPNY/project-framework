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
 *
 * <p>每个算法都同时提供 {@code String} 与 {@code byte[]} 重载。SM3 与 HMAC 的主要用途是
 * 二进制报文、文件流或序列化结果；若只能接受 {@code String}，调用方就必须自己
 * {@code new String(bytes, UTF_8).getBytes(UTF_8)}——这一步在非法 UTF-8 字节上会静默
 * 产生替换字符 U+FFFD，摘要与原始字节不符且没有任何报错。</p>
 *
 * <p><b>null 语义统一</b>：所有重载都对 null 入参抛 {@link NullPointerException}（JDK 惯例），
 * 不会出现“{@code String} 版抛 {@code IllegalArgumentException}、{@code byte[]} 版抛
 * {@code NullPointerException}”这种分裂，调用方因此可以写统一的兜底逻辑。</p>
 *
 * <p><b>SM3 需要可选依赖</b>：SM3 由 BouncyCastle 实现，而 {@code bcprov-jdk18on} 在
 * {@code framework-core} 中是 {@code optional} 依赖，<b>不会</b>随 starter 传递。直接调用
 * {@link #sm3Hex(String)} / {@link #sm3Hex(byte[])} 而类路径上没有 BouncyCastle 时，
 * 运行期抛 {@link NoClassDefFoundError}。需要 SM3 的项目必须自行声明：
 * <pre>{@code <dependency>
 *   <groupId>org.bouncycastle</groupId>
 *   <artifactId>bcprov-jdk18on</artifactId>
 *   <version>1.78.1</version>
 * </dependency>}</pre>
 * SHA-256 / SHA-512 / HMAC-SHA256 与常量时间比较只依赖 JDK，开箱即用。</p>
 */
public final class HashUtils {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private HashUtils() {
    }

    /** SHA-256，入参按 UTF-8 编码。 */
    public static String sha256Hex(String text) {
        Objects.requireNonNull(text, "text 不能为 null");
        return sha256Hex(text.getBytes(StandardCharsets.UTF_8));
    }

    /** SHA-256。 */
    public static String sha256Hex(byte[] data) {
        return toHex(digest("SHA-256", Objects.requireNonNull(data, "data 不能为 null")));
    }

    /** SHA-512，入参按 UTF-8 编码。 */
    public static String sha512Hex(String text) {
        Objects.requireNonNull(text, "text 不能为 null");
        return sha512Hex(text.getBytes(StandardCharsets.UTF_8));
    }

    /** SHA-512。 */
    public static String sha512Hex(byte[] data) {
        return toHex(digest("SHA-512", Objects.requireNonNull(data, "data 不能为 null")));
    }

    /**
     * 国密 SM3，入参按 UTF-8 编码。
     *
     * <p>需要调用方自行引入 BouncyCastle（{@code bcprov-jdk18on}，在 framework-core 中为
     * optional 依赖），否则运行期抛 {@link NoClassDefFoundError}。</p>
     */
    public static String sm3Hex(String text) {
        Objects.requireNonNull(text, "text 不能为 null");
        return sm3Hex(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 国密 SM3。
     *
     * <p>需要调用方自行引入 BouncyCastle（{@code bcprov-jdk18on}，在 framework-core 中为
     * optional 依赖），否则运行期抛 {@link NoClassDefFoundError}。</p>
     */
    public static String sm3Hex(byte[] data) {
        Objects.requireNonNull(data, "data 不能为 null");
        SM3Digest digest = new SM3Digest();
        digest.update(data, 0, data.length);
        byte[] output = new byte[digest.getDigestSize()];
        digest.doFinal(output, 0);
        return toHex(output);
    }

    /**
     * 使用 UTF-8 编码的文本与密钥计算 HMAC-SHA256（十六进制小写）。
     *
     * <p>密钥应为至少 32 字节的随机值；用可读口令当 HMAC 密钥熵不足。</p>
     */
    public static String hmacSha256Hex(String text, String secret) {
        Objects.requireNonNull(text, "text 不能为 null");
        Objects.requireNonNull(secret, "secret 不能为 null");
        return hmacSha256Hex(text.getBytes(StandardCharsets.UTF_8), secret.getBytes(StandardCharsets.UTF_8));
    }

    /** 计算 HMAC-SHA256（十六进制小写），适用于二进制报文。 */
    public static String hmacSha256Hex(byte[] data, byte[] secret) {
        Objects.requireNonNull(data, "data 不能为 null");
        Objects.requireNonNull(secret, "secret 不能为 null");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return toHex(mac.doFinal(data));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("当前 JVM 不支持 HmacSHA256", ex);
        }
    }

    /**
     * 常量时间字符串比较，适合比较签名或摘要；任一参数为 null 返回 false。
     *
     * <p>仅保证<b>等长</b>输入的比较时间不随内容变化；长度不同会立即返回 false，
     * 因此应比较等长的摘要（如 HMAC 输出），而不是变长的原始签名。</p>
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
}
