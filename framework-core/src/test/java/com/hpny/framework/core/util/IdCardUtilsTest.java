package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdCardUtilsTest {

    /** 公开文档中常用的示例号码，仅用于算法测试。 */
    private static final String SAMPLE_18 = "11010519491231002X";
    private static final String SAMPLE_15 = "110105491231002";
    /** 港澳台居民居住证：与居民身份证同结构，地址码 81/82/83。81 与 83 为公安局公布样式号码。 */
    private static final String SAMPLE_HK = "810000199408230021";
    private static final String SAMPLE_MO = "820000199408230023";
    private static final String SAMPLE_TW = "830000199201300022";

    @Test
    void validatesAndParses18DigitIdCard() {
        assertTrue(IdCardUtils.isValid(SAMPLE_18));
        assertTrue(IdCardUtils.isValid(SAMPLE_18.toLowerCase()));
        assertTrue(IdCardUtils.isValid("  " + SAMPLE_18 + "  "));
        assertEquals(LocalDate.of(1949, 12, 31), IdCardUtils.getBirthDate(SAMPLE_18));
        assertEquals("女", IdCardUtils.getGender(SAMPLE_18));
        assertEquals(0, IdCardUtils.getGenderCode(SAMPLE_18));
        assertEquals(74, IdCardUtils.getAge(SAMPLE_18, LocalDate.of(2024, 12, 30)));
        assertEquals("110105********002X", IdCardUtils.mask(SAMPLE_18));
    }

    @Test
    void validatesAndConvertsLegacy15DigitIdCard() {
        assertTrue(IdCardUtils.isValid(SAMPLE_15));
        assertEquals(SAMPLE_18, IdCardUtils.convert15To18(SAMPLE_15));
        assertEquals(LocalDate.of(1949, 12, 31), IdCardUtils.getBirthDate(SAMPLE_15));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.convert15To18(SAMPLE_18));
    }

    @Test
    void fifteenDigitIdsRejectHongKongMacauTaiwanPrefixes() {
        // 81/82/83 是 18 位港澳台居民居住证的地址码，71 是台湾省预留码，
        // 都不可能出现在 15 位历史身份证上；放行会污染实名/年龄/性别等下游计算。
        assertFalse(IdCardUtils.isValid("810000800101123"));
        assertFalse(IdCardUtils.isValid("820000800101123"));
        assertFalse(IdCardUtils.isValid("830000800101123"));
        assertFalse(IdCardUtils.isValid("710000800101123"));

        // 合法大陆 15 位仍然通过
        assertTrue(IdCardUtils.isValid(SAMPLE_15));
        assertTrue(IdCardUtils.isValid("110105800101123"));
    }

    @Test
    void rejectsInvalidNumbers() {
        assertFalse(IdCardUtils.isValid(null));
        assertFalse(IdCardUtils.isValid(""));
        assertFalse(IdCardUtils.isValid("12345"));
        assertFalse(IdCardUtils.isValid("110105194912310020"));
        assertFalse(IdCardUtils.isValid("11010519491331002X"));
        assertFalse(IdCardUtils.isValid("99010519491231002X"));
        assertFalse(IdCardUtils.isValid("11010549123100A"));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.getBirthDate("110105194912310020"));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.getAge(SAMPLE_18, null));
    }

    @Test
    void maskKeepsFifteenDigitFormAtFifteenCharacters() {
        assertEquals("110105*****1002", IdCardUtils.mask(SAMPLE_15));
    }

    @Test
    void maskRejectsAnythingThatIsNotAValidIdCard() {
        // mask 只服务于身份证号：非 15/18 位、位数正确但校验不通过的输入一律抛异常，
        // 不返回“看起来脱敏过”的原文。长度恰好 10 位时曾会原样返回，必须显式回归。
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.mask(null));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.mask(""));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.mask("12345"));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.mask("1234567890"));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.mask("abcdefghij"));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.mask("13800138000"));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.mask("1101051949123100X"));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.mask("110105194912310020"));
        assertThrows(IllegalArgumentException.class, () -> IdCardUtils.mask("99010519491231002X"));
    }

    @Test
    void supportsHongKongMacauTaiwanResidencePermits() {
        // 港澳台居民居住证与居民身份证共用 GB 11643 结构、MOD 11-2 校验位，
        // 并同样内嵌出生日期与性别位，因此不需要额外分支即可支持。
        assertTrue(IdCardUtils.isValid(SAMPLE_HK));
        assertTrue(IdCardUtils.isValid(SAMPLE_MO));
        assertTrue(IdCardUtils.isValid(SAMPLE_TW));

        assertEquals(LocalDate.of(1994, 8, 23), IdCardUtils.getBirthDate(SAMPLE_HK));
        assertEquals(LocalDate.of(1992, 1, 30), IdCardUtils.getBirthDate(SAMPLE_TW));
        assertEquals(0, IdCardUtils.getGenderCode(SAMPLE_HK), "第 17 位为偶数即女性");
        assertEquals("女", IdCardUtils.getGender(SAMPLE_TW));

        // 脱敏规则与身份证完全一致：前 6 后 4
        assertEquals("810000********0021", IdCardUtils.mask(SAMPLE_HK));
        assertEquals("820000********0023", IdCardUtils.mask(SAMPLE_MO));
        assertEquals("830000********0022", IdCardUtils.mask(SAMPLE_TW));
    }

    @Test
    void toleratesUnicodeWhitespaceAroundTheNumber() {
        // 全角空格（U+3000）与不换行空格（U+00A0）来自表单/Excel/OCR 粘贴，必须一并去除；
        // 只调 trim() 会把这些输入判成非法号码。
        String padded = "\u3000" + SAMPLE_18 + "\u00A0";
        assertEquals(SAMPLE_18, IdCardUtils.normalize(padded));
        assertTrue(IdCardUtils.isValid(padded));
        assertEquals("110105********002X", IdCardUtils.mask(padded));
    }

    @Test
    void rejectsDocumentsOutsideItsStructuredIdScope() {
        // 边界声明：护照/通行证没有校验位与内嵌生日，不属于本类范围，必须拒绝，
        // 否则调用方会以为拿到了一个"已校验"的结果。
        assertFalse(IdCardUtils.isValid("E12345678"));
        assertFalse(IdCardUtils.isValid("H1234567890"));
        assertFalse(IdCardUtils.isValid("M123456789"));
    }
}
