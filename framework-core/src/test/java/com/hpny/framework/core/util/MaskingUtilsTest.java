package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaskingUtilsTest {

    @Test
    void keepsHeadAndTailAndMasksTheMiddle() {
        assertEquals("110105********002X",
                MaskingUtils.maskHeadTail("11010519491231002X", 6, 4));
        assertEquals("E*******8", MaskingUtils.maskHeadTail("E12345678", 1, 1));
        // 首尾之外留出可隐藏内容时，隐藏段长度等于 length - head - tail
        assertEquals("ab***fg", MaskingUtils.maskHeadTail("abcdefg", 2, 2));
    }

    @Test
    void defaultRuleMatchesIdCardDisplayConvention() {
        assertEquals(MaskingUtils.DEFAULT_HEAD, 6);
        assertEquals(MaskingUtils.DEFAULT_TAIL, 4);
        assertEquals(MaskingUtils.maskHeadTail("11010519491231002X"),
                MaskingUtils.maskHeadTail("11010519491231002X", 6, 4));
    }

    @Test
    void masksEverythingWhenHeadAndTailWouldCoverTheWholeValue() {
        // 这是 IdCardUtils.mask 曾经的缺陷根因：10 位输入时首尾恰好覆盖全部字符，
        // 首尾恰好覆盖全部字符时曾返回原文。基元层必须保证绝不返回与入参相同的文本。
        assertEquals("**********", MaskingUtils.maskHeadTail("1234567890", 6, 4));
        assertEquals("**********", MaskingUtils.maskHeadTail("abcdefghij", 6, 4));
        assertEquals("*****", MaskingUtils.maskHeadTail("12345", 6, 4));
        assertEquals("******", MaskingUtils.maskHeadTail("abcdef", 3, 3));
        assertEquals("", MaskingUtils.maskHeadTail("", 6, 4));
    }

    @Test
    void masksAtLeastOneCharacterForAnyNonEmptyLength() {
        for (int length = 1; length <= 24; length++) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < length; i++) {
                sb.append((char) ('a' + i % 26));
            }
            String value = sb.toString();
            String masked = MaskingUtils.maskHeadTail(value, 6, 4);
            assertEquals(value.length(), masked.length(), "长度必须保持不变: " + value);
            assertNotEquals(value, masked, "绝不返回原文: " + value);
        }
        // 空串没有可泄漏内容，原样返回
        assertEquals("", MaskingUtils.maskHeadTail("", 6, 4));
    }

    @Test
    void supportsZeroHeadOrTail() {
        assertEquals("***", MaskingUtils.maskHeadTail("abc", 0, 0));
        assertEquals("*****fg", MaskingUtils.maskHeadTail("abcdefg", 0, 2));
        assertEquals("ab*****", MaskingUtils.maskHeadTail("abcdefg", 2, 0));
    }

    @Test
    void nullStaysNull() {
        assertNull(MaskingUtils.maskHeadTail(null));
        assertNull(MaskingUtils.maskHeadTail(null, 6, 4));
    }

    @Test
    void negativeHeadOrTailIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> MaskingUtils.maskHeadTail("abc", -1, 4));
        assertThrows(IllegalArgumentException.class, () -> MaskingUtils.maskHeadTail("abc", 6, -1));
    }

    @Test
    void headAndTailSumOverflowStillMasksEverything() {
        assertEquals("******", MaskingUtils.maskHeadTail("abcdef", Integer.MAX_VALUE, 1));
        assertEquals("******", MaskingUtils.maskHeadTail("abcdef", Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertNull(MaskingUtils.maskHeadTail(null, Integer.MAX_VALUE, Integer.MAX_VALUE));
    }

    @Test
    void maskedValueKeepsOnlyTheDeclaredEdges() {
        String masked = MaskingUtils.maskHeadTail("11010519491231002X", 6, 4);
        assertTrue(masked.startsWith("110105"));
        assertTrue(masked.endsWith("002X"));
        assertTrue(masked.contains("********"));
    }
}
