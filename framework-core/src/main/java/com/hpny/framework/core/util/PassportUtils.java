package com.hpny.framework.core.util;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 护照号码的<b>格式</b>校验与脱敏。
 *
 * <p>与 {@link IdCardUtils} 有本质区别：护照号码是<b>不透明字符串</b>——没有校验位、
 * 没有内嵌出生日期、没有性别编码。因此本类只能做"像不像护照号"的格式与字符集判断，
 * <b>不能</b>判断真伪、国籍或持有人信息。真实性必须由第三方实名核验接口保证，
 * 本地格式校验只用于快速拦掉明显误填。</p>
 *
 * <p>判据取 ICAO DOC 9303 对机读旅行证件号码的通用约束：由大写字母或数字组成，
 * 最长 9 位。本类要求至少 5 位——更短的输入更可能是误填而非真实证件号。
 * 中国普通护照为"1 位字母 + 8 位数字"（如 {@code E12345678}、旧版 {@code G12345678}），
 * 自然落在此范围内。</p>
 *
 * <p>本类<b>不</b>覆盖港澳通行证、台胞证、军官证、户口簿等其他证件；
 * 它们是各自独立的格式，需要时另建工具类，不要往这里堆分支。</p>
 *
 * <p>定位：P2 增强项。本类按“后续可能接入护照”预留，若确认无此需求可直接删除，
 * 不影响其他工具类。</p>
 */
public final class PassportUtils {

    private static final int MIN_LENGTH = 5;
    private static final int MAX_LENGTH = 9;
    private static final Pattern PASSPORT_NUMBER =
            Pattern.compile("[A-Z0-9]{" + MIN_LENGTH + "," + MAX_LENGTH + "}");

    /** 护照号较短且无内嵌结构，只保留首尾各 1 位，比证件号更保守。 */
    private static final int MASK_HEAD = 1;
    private static final int MASK_TAIL = 1;

    private PassportUtils() {
    }

    /**
     * 判断是否为格式合法的护照号码；不做任何真实性核验。
     *
     * @param passportNo 护照号码，可为 {@code null}
     * @return 合法返回 {@code true}；{@code null}、空白或格式不符返回 {@code false}
     */
    public static boolean isValid(String passportNo) {
        String normalized = normalize(passportNo);
        return normalized != null && PASSPORT_NUMBER.matcher(normalized).matches();
    }

    /**
     * 去除首尾空白并转为大写；空白输入返回 {@code null}。
     */
    public static String normalize(String passportNo) {
        String stripped = CharUtils.strip(passportNo);
        if (stripped == null) {
            return null;
        }
        String normalized = stripped.toUpperCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }

    /**
     * 护照号脱敏：保留首 1 位与末 1 位，例如 {@code E12345678} 脱敏为 {@code E*******8}。
     *
     * <p>与 {@link IdCardUtils#mask} 保持同一约定：只接受格式合法的护照号，
     * 其他输入一律抛 {@link IllegalArgumentException}，不做"看起来脱敏过"的部分掩码。
     * 需要对任意字符串打码时请直接用 {@link MaskingUtils#maskHeadTail(String, int, int)}。</p>
     *
     * @param passportNo 护照号码
     * @return 脱敏后的文本，长度与归一化后的入参一致
     * @throws IllegalArgumentException 入参为 {@code null} 或不是格式合法的护照号
     */
    public static String mask(String passportNo) {
        String normalized = normalize(passportNo);
        if (normalized == null) {
            throw new IllegalArgumentException("护照号码不能为空");
        }
        if (!isValid(normalized)) {
            // 不在异常消息里回显明文证件号，避免被日志记录后造成二次泄漏
            throw new IllegalArgumentException("护照号码格式不合法");
        }
        return MaskingUtils.maskHeadTail(normalized, MASK_HEAD, MASK_TAIL);
    }
}
