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
    }
}
