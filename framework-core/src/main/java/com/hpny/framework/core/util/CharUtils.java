package com.hpny.framework.core.util;

/**
 * 内部使用的 Unicode 空白处理。
 *
 * <p>{@link String#trim()} 只去除 {@code <= U+0020} 的字符，去不掉<b>全角空格（U+3000）</b>与
 * <b>不换行空格（U+00A0）</b>。中文业务系统的输入大量来自网页表单、Excel 与 OCR 粘贴，
 * 这两种空白非常常见；漏判会直接表现为“用户粘贴的号码明明是对的却提示非法”。</p>
 *
 * <p>判定用 {@link Character#isWhitespace(char)} 与 {@link Character#isSpaceChar(char)} 取并集：
 * 前者覆盖 U+3000，后者覆盖 U+00A0（以及 U+2007、U+202F 等）。</p>
 */
final class CharUtils {

    private CharUtils() {
    }

    /** 入参为 {@code null} 或仅含 Unicode 空白时返回 {@code true}。 */
    static boolean isBlank(String value) {
        if (value == null) {
            return true;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!isBlankChar(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** 去除首尾的 Unicode 空白；入参为 {@code null} 时返回 {@code null}。 */
    static String strip(String value) {
        if (value == null) {
            return null;
        }
        int start = 0;
        int end = value.length();
        while (start < end && isBlankChar(value.charAt(start))) {
            start++;
        }
        while (end > start && isBlankChar(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean isBlankChar(char ch) {
        return Character.isWhitespace(ch) || Character.isSpaceChar(ch);
    }
}
