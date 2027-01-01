package com.hpny.framework.core.util;

import java.util.Arrays;

/**
 * 通用脱敏工具：保留首尾、隐藏中间的"打码"动作。
 *
 * <p>这是跨证件类型、跨字段唯一真正通用的脱敏语义，因此独立出来供各类证件工具复用
 * （见 {@link IdCardUtils}、{@link PassportUtils}）。注意与日志脱敏区分：
 * {@code LogSanitizer} 是"按字段名整值替换为 ***"，属于日志层职责，
 * 与本类"保留部分原文用于展示"的语义不同，不要混用。</p>
 *
 * <p>本类只做字符串变换，不判断输入是否为合法证件号；是否允许对非证件输入打码
 * 由各调用方自行决定。但本类对<b>非空入参</b>保证一件事：<b>被星号覆盖的位置上，原文里的
 * 任何非星号字符都不会出现在返回值中</b>——当首尾保留位数已经覆盖整个字符串时，整体替换为
 * 等长星号，杜绝"看起来脱敏过、实际还原得出原文"的假脱敏。仅当入参本身已是与结果相同的
 * 星号形态（例如 {@code "***"} 或 {@code "ab**cd"} 按前 2 后 2 处理）时返回值才可能与入参
 * 相同，此时并没有新的信息可泄漏。空串没有可泄漏内容，原样返回空串。</p>
 */
public final class MaskingUtils {

    /** 默认保留的前缀字符数，与证件号展示习惯一致。 */
    public static final int DEFAULT_HEAD = 6;
    /** 默认保留的后缀字符数，与证件号展示习惯一致。 */
    public static final int DEFAULT_TAIL = 4;

    private MaskingUtils() {
    }

    /**
     * 使用默认规则脱敏：保留前 {@value #DEFAULT_HEAD} 位与后 {@value #DEFAULT_TAIL} 位。
     *
     * @param value 待脱敏文本，为 {@code null} 时返回 {@code null}
     * @return 脱敏后的文本，长度与入参一致
     */
    public static String maskHeadTail(String value) {
        return maskHeadTail(value, DEFAULT_HEAD, DEFAULT_TAIL);
    }

    /**
     * 保留前 {@code head} 位与后 {@code tail} 位，中间用 {@code *} 替换。
     *
     * <p>当输入长度不足以在首尾之外留出可隐藏内容（即 {@code length <= head + tail}）时，
     * 整体替换为等长星号。因此返回值长度恒等于入参长度，且不会泄漏被隐藏位置上的任何原文。</p>
     *
     * @param value 待脱敏文本，为 {@code null} 时返回 {@code null}
     * @param head  保留的前缀字符数，必须大于等于 0
     * @param tail  保留的后缀字符数，必须大于等于 0
     * @return 脱敏后的文本；入参为 {@code null} 时返回 {@code null}
     * @throws IllegalArgumentException {@code head} 或 {@code tail} 为负数
     */
    public static String maskHeadTail(String value, int head, int tail) {
        if (head < 0 || tail < 0) {
            throw new IllegalArgumentException("head 与 tail 不能为负数");
        }
        if (value == null) {
            return null;
        }
        int length = value.length();
        if (length <= (long) head + (long) tail) {
            return repeat('*', length);
        }
        return value.substring(0, head)
                + repeat('*', length - head - tail)
                + value.substring(length - tail);
    }

    private static String repeat(char ch, int count) {
        char[] chars = new char[count];
        Arrays.fill(chars, ch);
        return new String(chars);
    }
}
