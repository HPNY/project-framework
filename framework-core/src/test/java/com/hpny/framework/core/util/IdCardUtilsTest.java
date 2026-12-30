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
        // 不再返回"看起来脱敏过"的原文。长度恰好 10 位时旧实现会原样返回，必须显式回归。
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
}
