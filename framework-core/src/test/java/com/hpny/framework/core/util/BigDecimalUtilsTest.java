package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BigDecimalUtilsTest {

    @Test
    void arithmeticIsExactForDecimalInputs() {
        assertEquals(new BigDecimal("0.3"),
                BigDecimalUtils.add(new BigDecimal("0.1"), new BigDecimal("0.2")));
        assertEquals(new BigDecimal("0.1"),
                BigDecimalUtils.sub(new BigDecimal("0.3"), new BigDecimal("0.2")));
        assertEquals(new BigDecimal("0.06"),
                BigDecimalUtils.mul(new BigDecimal("0.2"), new BigDecimal("0.3")));
        assertEquals(new BigDecimal("0.3333333333"),
                BigDecimalUtils.div(new BigDecimal("1"), new BigDecimal("3")));
        assertEquals(0.3, BigDecimalUtils.add(0.1, 0.2));
        assertEquals(0.3333, BigDecimalUtils.div(1.0, 3.0, 4));
    }

    @Test
    void roundingUsesHalfUp() {
        assertEquals(new BigDecimal("2.35"),
                BigDecimalUtils.round(new BigDecimal("2.345"), 2));
        assertEquals(new BigDecimal("-2.35"),
                BigDecimalUtils.round(new BigDecimal("-2.345"), 2));
        assertEquals(1.24, BigDecimalUtils.round(1.235, 2));
        assertEquals(new BigDecimal("12.30"),
                BigDecimalUtils.round(new BigDecimal("12.3"), 2));
    }

    @Test
    void percentageAndText() {
        assertEquals(new BigDecimal("33.33"), BigDecimalUtils.percent(1, 3, 2));
        assertEquals("33.33%", BigDecimalUtils.percentText(1, 3, 2));
        assertEquals("-33.33%", BigDecimalUtils.percentText(-1, 3, 2));
        assertEquals("0.00%", BigDecimalUtils.percentText(0, 5, 2));
        assertThrows(ArithmeticException.class, () -> BigDecimalUtils.percent(1, 0, 2));
    }

    @Test
    void parseHandlesBlankAndRejectsInvalidText() {
        assertNull(BigDecimalUtils.parse(null));
        assertNull(BigDecimalUtils.parse("   "));
        assertEquals(new BigDecimal("123.45"), BigDecimalUtils.parse(" 123.45 "));
        assertThrows(NumberFormatException.class, () -> BigDecimalUtils.parse("abc"));
    }

    @Test
    void parseTreatsUnicodeWhitespaceAsBlank() {
        assertNull(BigDecimalUtils.parse("\u3000"));
        assertNull(BigDecimalUtils.parse("\u00A0"));
        assertEquals(new BigDecimal("123.45"), BigDecimalUtils.parse("\u3000 123.45 \u00A0"));
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertThrows(ArithmeticException.class,
                () -> BigDecimalUtils.div(BigDecimal.ONE, BigDecimal.ZERO, 2));
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalUtils.div(BigDecimal.ONE, BigDecimal.TEN, -1));
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalUtils.round((BigDecimal) null, 2));
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalUtils.add(null, BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalUtils.sub(BigDecimal.ONE, null));
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalUtils.mul(null, BigDecimal.ONE));
        assertThrows(ArithmeticException.class,
                () -> BigDecimalUtils.div(1.0, 0.0, 2));
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalUtils.percent(1, 2, -1));
    }

    @Test
    void formatsWithGroupingAndFixedScale() {
        assertEquals("1,234,567.90",
                BigDecimalUtils.format(new BigDecimal("1234567.895"), 2, true));
        assertEquals("1234567.90",
                BigDecimalUtils.format(new BigDecimal("1234567.895"), 2, false));
        assertEquals("-1,234.57",
                BigDecimalUtils.format(new BigDecimal("-1234.565"), 2, true));
        assertEquals("1,235", BigDecimalUtils.format(new BigDecimal("1234.5"), 0, true));
        assertEquals("0.00", BigDecimalUtils.format(BigDecimal.ZERO, 2, true));
    }

    @Test
    void formatsScientificNotationWithSwitch() {
        assertEquals("1.23E4", BigDecimalUtils.format(new BigDecimal("12345.678"), 2, false, true));
        assertEquals("1.23E-5", BigDecimalUtils.format(new BigDecimal("0.000012345"), 2, false, true));
        // 科学计数法忽略 grouping
        assertEquals("1.23E4", BigDecimalUtils.format(new BigDecimal("12345.678"), 2, true, true));
        assertEquals("12345.68", BigDecimalUtils.format(new BigDecimal("12345.678"), 2, false, false));
    }

    @Test
    void formatsPercentagesWithGrouping() {
        assertEquals("33.33%", BigDecimalUtils.formatPercent(new BigDecimal("0.3333"), 2, false));
        assertEquals("12.35%", BigDecimalUtils.formatPercent(new BigDecimal("0.12345"), 2, false));
        assertEquals("1,234.50%", BigDecimalUtils.formatPercent(new BigDecimal("12.345"), 2, true));
        assertEquals("1,234,567.00%", BigDecimalUtils.percentText(1234567, 100, 2, true));
        assertEquals("33.33%", BigDecimalUtils.percentText(1, 3, 2, false));
        assertEquals("33.33%", BigDecimalUtils.percentText(1, 3, 2));
    }

    @Test
    void formattingRejectsNullAndNegativeScale() {
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalUtils.format(null, 2, true));
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalUtils.format(new BigDecimal("1.23"), -1, true));
        assertThrows(IllegalArgumentException.class,
                () -> BigDecimalUtils.formatPercent(null, 2, true));
        assertThrows(ArithmeticException.class,
                () -> BigDecimalUtils.percentText(1, 0, 2, true));
    }
}
