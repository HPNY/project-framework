package com.hpny.framework.core.util;

import java.util.Locale;
import java.util.Set;

/**
 * 宽容的布尔值解析。
 *
 * <p>业务系统里布尔值可能来自 JSON、表单、配置或数据库，常见写法包括
 * {@code "1"/"0"}、{@code "Y"/"N"}、{@code "true"/"false"}、{@code "yes"/"no"}、{@code "on"/"off"}。
 * 本工具统一识别这些写法，忽略首尾 Unicode 空白与大小写；不认识的文本不会被静默当作 false。</p>
 */
public final class BooleanUtils {

    private static final Set<String> TRUE_VALUES = Set.of("true", "1", "y", "yes", "on", "t");
    private static final Set<String> FALSE_VALUES = Set.of("false", "0", "n", "no", "off", "f");

    private BooleanUtils() {
    }

    /**
     * 解析布尔值：{@code null} 或仅含 Unicode 空白的输入返回 {@code null}；
     * 无法识别的文本抛出 {@link IllegalArgumentException}。
     *
     * @param value 原始文本
     * @return {@code true} / {@code false}，空白输入为 {@code null}
     * @throws IllegalArgumentException 文本不是可识别的布尔值
     */
    public static Boolean parse(String value) {
        String normalized = normalize(value);
        if (normalized == null) {
            return null;
        }
        if (TRUE_VALUES.contains(normalized)) {
            return Boolean.TRUE;
        }
        if (FALSE_VALUES.contains(normalized)) {
            return Boolean.FALSE;
        }
        throw new IllegalArgumentException("无法识别的布尔值: " + value);
    }

    /**
     * 解析布尔值，无法识别或空白时返回 {@code defaultValue}，不抛异常。
     *
     * @param value        原始文本，可为 {@code null}
     * @param defaultValue 无法识别时使用的默认值
     */
    public static boolean parseBoolean(String value, boolean defaultValue) {
        String normalized = normalize(value);
        if (normalized == null) {
            return defaultValue;
        }
        if (TRUE_VALUES.contains(normalized)) {
            return true;
        }
        if (FALSE_VALUES.contains(normalized)) {
            return false;
        }
        return defaultValue;
    }

    private static String normalize(String value) {
        String stripped = CharUtils.strip(value);
        if (stripped == null || stripped.isEmpty()) {
            return null;
        }
        return stripped.toLowerCase(Locale.ROOT);
    }
}
