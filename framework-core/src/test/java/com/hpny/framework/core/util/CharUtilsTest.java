package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CharUtilsTest {

    /** 全角空格。 */
    private static final String IDEOGRAPHIC_SPACE = "\u3000";
    /** 不换行空格。 */
    private static final String NBSP = "\u00A0";

    @Test
    void stripsAsciiAndUnicodeWhitespace() {
        assertEquals("abc", CharUtils.strip("  abc  "));
        assertEquals("abc", CharUtils.strip(IDEOGRAPHIC_SPACE + "abc" + IDEOGRAPHIC_SPACE));
        assertEquals("abc", CharUtils.strip(NBSP + "abc" + NBSP));
        assertEquals("abc", CharUtils.strip(" \u3000\u00A0abc\u00A0\u3000 "));
    }

    @Test
    void stripKeepsInternalWhitespaceAndHandlesNull() {
        assertEquals("a b", CharUtils.strip(" a b "));
        assertNull(CharUtils.strip(null));
        assertEquals("", CharUtils.strip(IDEOGRAPHIC_SPACE));
    }

    @Test
    void detectsUnicodeBlank() {
        assertTrue(CharUtils.isBlank(null));
        assertTrue(CharUtils.isBlank(""));
        assertTrue(CharUtils.isBlank("  "));
        assertTrue(CharUtils.isBlank(IDEOGRAPHIC_SPACE));
        assertTrue(CharUtils.isBlank(NBSP));
        assertTrue(CharUtils.isBlank(" \u3000\u00A0 "));
        assertFalse(CharUtils.isBlank(" x "));
    }

    /** 记录 trim() 的局限性，说明本类存在的理由。 */
    @Test
    void plainTrimWouldNotRemoveThese() {
        assertEquals(IDEOGRAPHIC_SPACE, IDEOGRAPHIC_SPACE.trim());
        assertEquals(NBSP, NBSP.trim());
    }
}
