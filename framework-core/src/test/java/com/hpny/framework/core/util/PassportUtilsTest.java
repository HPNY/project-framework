package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PassportUtilsTest {

    /** 中国普通护照：1 位字母 + 8 位数字。 */
    private static final String SAMPLE_E = "E12345678";
    private static final String SAMPLE_G = "G87654321";

    @Test
    void acceptsChineseOrdinaryPassportNumbers() {
        assertTrue(PassportUtils.isValid(SAMPLE_E));
        assertTrue(PassportUtils.isValid(SAMPLE_G));
        assertTrue(PassportUtils.isValid("D12345678"), "外交/公务护照同为字母+8位数字");
        assertTrue(PassportUtils.isValid(SAMPLE_E.toLowerCase()), "不区分大小写");
        assertTrue(PassportUtils.isValid("  " + SAMPLE_E + "  "), "容忍首尾空白");
        assertTrue(PassportUtils.isValid("E1234"), "下界：恰好 5 位");
    }

    @Test
    void rejectsAnythingThatIsNotAPassportNumber() {
        assertFalse(PassportUtils.isValid(null));
        assertFalse(PassportUtils.isValid(""));
        assertFalse(PassportUtils.isValid("   "));
        assertFalse(PassportUtils.isValid("E123"), "少于 5 位，更可能是误填");
        assertFalse(PassportUtils.isValid("E1234567890"), "超过 ICAO 的 9 位上限");
        assertFalse(PassportUtils.isValid("E-12345678"), "不接受分隔符");
        assertFalse(PassportUtils.isValid("E1234 678"), "不接受内部空白");
        assertFalse(PassportUtils.isValid("护照"), "不接受非 ASCII 字符");
        // 边界：18 位身份证号不是护照号
        assertFalse(PassportUtils.isValid("11010519491231002X"));
    }

    @Test
    void normalizesToTrimmedUpperCase() {
        assertEquals(SAMPLE_E, PassportUtils.normalize("  " + SAMPLE_E.toLowerCase() + "  "));
        assertNull(PassportUtils.normalize(null));
        assertNull(PassportUtils.normalize("   "));
    }

    @Test
    void toleratesUnicodeSurroundingWhitespaceLikeOtherDocumentUtils() {
        String padded = "\u3000" + SAMPLE_E.toLowerCase() + "\u00A0";

        assertTrue(PassportUtils.isValid(padded));
        assertEquals(SAMPLE_E, PassportUtils.normalize(padded));
        assertEquals("E*******8", PassportUtils.mask(padded));
        assertFalse(PassportUtils.isValid("\u3000\u00A0"));
        assertNull(PassportUtils.normalize("\u3000\u00A0"));
    }

    @Test
    void maskKeepsOnlyFirstAndLastCharacter() {
        assertEquals("E*******8", PassportUtils.mask(SAMPLE_E));
        assertEquals(SAMPLE_E.length(), PassportUtils.mask(SAMPLE_E).length(), "长度保持不变");
        assertNotEquals(SAMPLE_E, PassportUtils.mask(SAMPLE_E));
    }

    @Test
    void maskRejectsInvalidPassportNumbers() {
        // 与 IdCardUtils.mask 同一约定：不做"看起来脱敏过"的部分掩码。
        assertThrows(IllegalArgumentException.class, () -> PassportUtils.mask(null));
        assertThrows(IllegalArgumentException.class, () -> PassportUtils.mask(""));
        assertThrows(IllegalArgumentException.class, () -> PassportUtils.mask("abc"));
        assertThrows(IllegalArgumentException.class, () -> PassportUtils.mask("E1234567890"));
    }

    @Test
    void maskErrorDoesNotEchoTheRawPassportNumber() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> PassportUtils.mask("E1234567890"));
        assertFalse(ex.getMessage() != null && ex.getMessage().contains("E1234567890"),
                "异常消息不应包含明文证件号: " + ex.getMessage());
    }
}
