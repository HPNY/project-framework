package com.hpny.framework.core.util;

import java.security.SecureRandom;

/**
 * 安全随机字符串生成，用于验证码、一次性令牌、请求随机串等场景。
 *
 * <p>使用 {@link SecureRandom} 而不是 {@link java.util.Random}：后者是可预测的线性同余发生器，
 * 观测到少量输出即可推算出后续序列，用于验证码或令牌等同于没有随机性。</p>
 *
 * <p><b>不要用它生成密钥</b>。密钥应使用 {@link AesGcmUtils#generateKey()}，
 * 或直接由 {@link SecureRandom} 产生等长随机字节。</p>
 */
public final class RandomStringUtils {

    private static final char[] ALPHANUMERIC =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray();
    private static final char[] NUMERIC = "0123456789".toCharArray();
    private static final char[] LETTERS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray();

    private static final SecureRandom RANDOM = new SecureRandom();

    private RandomStringUtils() {
    }

    /**
     * 生成由大小写字母与数字组成的随机串。
     *
     * @param length 长度，必须大于 0
     * @return 随机串
     * @throws IllegalArgumentException 长度不合法
     */
    public static String alphanumeric(int length) {
        return random(length, ALPHANUMERIC);
    }

    /**
     * 生成纯数字随机串，适用于短信/邮件验证码。
     *
     * @param length 长度，必须大于 0
     * @return 随机串
     */
    public static String numeric(int length) {
        return random(length, NUMERIC);
    }

    /**
     * 生成由大小写字母组成的随机串。
     *
     * @param length 长度，必须大于 0
     * @return 随机串
     */
    public static String letters(int length) {
        return random(length, LETTERS);
    }

    private static String random(int length, char[] alphabet) {
        if (length < 1) {
            throw new IllegalArgumentException("length 必须大于 0，实际为 " + length);
        }
        char[] result = new char[length];
        for (int i = 0; i < length; i++) {
            result[i] = alphabet[RANDOM.nextInt(alphabet.length)];
        }
        return new String(result);
    }
}
