package com.hpny.framework.core.util;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 中国居民身份证号码工具（18 位与历史 15 位），并覆盖同结构的港澳台居民居住证。
 *
 * <p>提供校验、解析、15/18 位转换与脱敏能力。<b>不提供</b>身份证生成：用非安全随机数
 * 生成证件号只会产出虚假身份信息，任何场景都不应使用。</p>
 *
 * <p>支持范围：
 * <ul>
 *   <li>居民身份证：18 位（现行）与 15 位（历史）；</li>
 *   <li>港澳台居民居住证：18 位，地址码分别为 81（香港）、82（澳门）、83（台湾）。
 *       它与居民身份证共用同一套 GB 11643 结构、同一套 MOD 11-2 校验算法，
 *       且同样内嵌出生日期与性别位，因此天然适用，不需要额外的分支逻辑。</li>
 * </ul>
 *
 * <p>护照、通行证等"无校验位、无内嵌生日与性别"的证件<b>不属于</b>本类的
 * "结构化证件"范围——它们的结构不同，需要独立的工具类（见 {@link PassportUtils}）。
 * 边界应画在"有没有内嵌结构与校验位"上，而不是画在"是不是证件"上。</p>
 */
public final class IdCardUtils {

    private static final int LENGTH_15 = 15;
    private static final int LENGTH_18 = 18;
    private static final int[] WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
    private static final DateTimeFormatter BIRTH_FORMATTER =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);
    /**
     * 行政区划码前两位。除 31 个省级区划外，还包含港澳台居民居住证的
     * 81（香港）、82（澳门）、83（台湾），以及预留未实际发号的 71（台湾省）。
     */
    private static final Set<String> PROVINCE_CODES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "11", "12", "13", "14", "15",
            "21", "22", "23",
            "31", "32", "33", "34", "35", "36", "37",
            "41", "42", "43", "44", "45", "46",
            "50", "51", "52", "53", "54",
            "61", "62", "63", "64", "65",
            "71", "81", "82", "83"
    )));

    /**
     * 15 位历史身份证允许的行政区划码。
     *
     * <p>15 位证件只可能是大陆历史居民身份证，而 81/82/83（港澳台居民居住证）与 71（台湾省预留）
     * 只存在于 18 位编号体系中。若与 18 位共用同一集合，{@code 810000800101123} 这类结构上
     * 不可能存在的号码会被判为合法，污染实名/年龄/性别等下游计算。</p>
     */
    private static final Set<String> PROVINCE_CODES_15 = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "11", "12", "13", "14", "15",
            "21", "22", "23",
            "31", "32", "33", "34", "35", "36", "37",
            "41", "42", "43", "44", "45", "46",
            "50", "51", "52", "53", "54",
            "61", "62", "63", "64", "65"
    )));

    private IdCardUtils() {
    }

    /**
     * 校验身份证号码；兼容 15 位和 18 位，18 位末尾的 x 不区分大小写。
     */
    public static boolean isValid(String idCard) {
        String normalized = normalize(idCard);
        if (normalized == null) {
            return false;
        }
        if (normalized.length() == LENGTH_15) {
            return isValid15(normalized);
        }
        return normalized.length() == LENGTH_18 && isValid18(normalized);
    }

    /**
     * 去除首尾空白并将末尾的 x 转为大写 X。
     *
     * <p>空白判定是 Unicode 感知的：全角空格（U+3000）与不换行空格（U+00A0）同样会被去除，
     * 而 {@link String#trim()} 做不到——中文输入从表单、Excel 或 OCR 粘贴时这两种很常见。</p>
     */
    public static String normalize(String idCard) {
        String stripped = CharUtils.strip(idCard);
        if (stripped == null) {
            return null;
        }
        String normalized = stripped.toUpperCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }

    /**
     * 解析出生日期，非法或无效号码抛出 {@link IllegalArgumentException}。
     */
    public static LocalDate getBirthDate(String idCard) {
        String value = requireValid18(idCard);
        return LocalDate.parse(value.substring(6, 14), BIRTH_FORMATTER);
    }

    /**
     * 返回性别文本："男" 或 "女"。
     */
    public static String getGender(String idCard) {
        return getGenderCode(idCard) == 1 ? "男" : "女";
    }

    /**
     * 返回性别编码：1-男，0-女。
     */
    public static int getGenderCode(String idCard) {
        String value = requireValid18(idCard);
        return (value.charAt(16) - '0') % 2 == 1 ? 1 : 0;
    }

    /**
     * 计算截至今天的周岁。
     */
    public static int getAge(String idCard) {
        return getAge(idCard, LocalDate.now());
    }

    /**
     * 计算截至指定日期的周岁。
     */
    public static int getAge(String idCard, LocalDate onDate) {
        if (onDate == null) {
            throw new IllegalArgumentException("onDate 不能为 null");
        }
        return DateTimeUtils.age(getBirthDate(idCard), onDate);
    }

    /**
     * 将 15 位身份证号码转换为 18 位；输入非法时抛出 {@link IllegalArgumentException}。
     */
    public static String convert15To18(String idCard15) {
        String normalized = normalize(idCard15);
        if (normalized == null || normalized.length() != LENGTH_15 || !isValid15(normalized)) {
            throw new IllegalArgumentException("无效的 15 位身份证号");
        }
        String first17 = normalized.substring(0, 6) + "19" + normalized.substring(6);
        return first17 + calculateCheckCode(first17);
    }

    /**
     * 身份证号脱敏：保留前 6 位与后 4 位，例如 {@code 110105********002X}；
     * 港澳台居民居住证同理，例如 {@code 810000********0021}。
     *
     * <p>本方法只服务于身份证号本身：入参必须是合法的 15 位或 18 位号码，其他位数
     * 或校验不通过的输入一律抛 {@link IllegalArgumentException}，不做"尽力而为"的
     * 部分掩码——避免调用方把未脱敏的原文误当成已脱敏结果写进日志或响应。</p>
     *
     * <p>"保留首尾、隐藏中间"的具体动作由 {@link MaskingUtils} 提供，
     * 其他证件类型应复用同一实现，不要各写一遍。</p>
     *
     * @throws IllegalArgumentException 入参为 null、位数不是 15/18，或不是合法身份证号
     */
    public static String mask(String idCard) {
        return MaskingUtils.maskHeadTail(requireValid(idCard));
    }

    private static boolean isValid18(String idCard) {
        if (!idCard.matches("\\d{17}[0-9X]") || !isValidProvince(idCard)) {
            return false;
        }
        if (!isValidBirthDate(idCard.substring(6, 14))) {
            return false;
        }
        return calculateCheckCode(idCard.substring(0, 17)) == idCard.charAt(17);
    }

    private static boolean isValid15(String idCard) {
        return idCard.matches("\\d{15}")
                && isValidProvince15(idCard)
                && isValidBirthDate("19" + idCard.substring(6, 12));
    }

    private static boolean isValidProvince15(String idCard) {
        return PROVINCE_CODES_15.contains(idCard.substring(0, 2));
    }

    private static boolean isValidProvince(String idCard) {
        return PROVINCE_CODES.contains(idCard.substring(0, 2));
    }

    private static boolean isValidBirthDate(String compactDate) {
        try {
            LocalDate.parse(compactDate, BIRTH_FORMATTER);
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    private static char calculateCheckCode(String first17) {
        int sum = 0;
        for (int i = 0; i < first17.length(); i++) {
            sum += (first17.charAt(i) - '0') * WEIGHTS[i];
        }
        return CHECK_CODES[sum % 11];
    }

    /**
     * 归一化并按位数卡死：只接受合法的 15 位或 18 位身份证号，返回归一化后的原文。
     */
    private static String requireValid(String idCard) {
        String normalized = normalize(idCard);
        if (normalized == null) {
            throw new IllegalArgumentException("身份证号不能为空");
        }
        if (normalized.length() != LENGTH_15 && normalized.length() != LENGTH_18) {
            throw new IllegalArgumentException(
                    "身份证号位数必须为 15 或 18 位，实际为 " + normalized.length() + " 位");
        }
        if (!isValid(normalized)) {
            throw new IllegalArgumentException("无效的身份证号");
        }
        return normalized;
    }

    private static String requireValid18(String idCard) {
        String normalized = requireValid(idCard);
        return normalized.length() == LENGTH_15 ? convert15To18(normalized) : normalized;
    }

}
