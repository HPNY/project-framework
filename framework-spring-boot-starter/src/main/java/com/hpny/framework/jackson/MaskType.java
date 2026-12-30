package com.hpny.framework.jackson;

/**
 * {@link Masked} 支持的脱敏方式。
 */
public enum MaskType {

    /**
     * 全部替换为等长星号。适用于口令、令牌、密钥等不应外泄任何字符的值。
     */
    ALL,

    /**
     * 保留前 3 位与后 4 位，中间打码，例如 {@code 138****8000}。适用于手机号。
     */
    MOBILE,

    /**
     * 身份证/港澳台居民居住证脱敏：保留前 6 位与后 4 位。
     * 值不是合法证件号时退化为整值打码，绝不原样输出。
     */
    ID_CARD
}
