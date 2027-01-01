package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DateTimeUtilsTest {

    private static final LocalDate SAMPLE_DATE = LocalDate.of(2024, 5, 17);
    private static final LocalDateTime SAMPLE_DATE_TIME = LocalDateTime.of(2024, 5, 17, 9, 8, 7);

    @Test
    void parseAndFormatStandardValues() {
        assertEquals(SAMPLE_DATE, DateTimeUtils.parseDate(" 2024-05-17 "));
        assertEquals(SAMPLE_DATE_TIME, DateTimeUtils.parseDateTime("2024-05-17 09:08:07"));
        assertEquals("2024-05-17", DateTimeUtils.formatDate(SAMPLE_DATE));
        assertEquals("2024-05-17 09:08:07", DateTimeUtils.formatDateTime(SAMPLE_DATE_TIME));
        assertEquals("20240517", DateTimeUtils.format(SAMPLE_DATE, "yyyyMMdd"));
        assertEquals("2024/05/17 09:08", DateTimeUtils.format(SAMPLE_DATE_TIME, "yyyy/MM/dd HH:mm"));
        assertNull(DateTimeUtils.parseDate("   "));
        assertNull(DateTimeUtils.parseDateTime(null));
        assertNull(DateTimeUtils.formatDate(null));
        assertNull(DateTimeUtils.formatDateTime(null));
    }

    @Test
    void invalidInputIsNotSilentlySwallowed() {
        assertThrows(DateTimeParseException.class, () -> DateTimeUtils.parseDate("2024-02-30"));
        assertThrows(DateTimeParseException.class, () -> DateTimeUtils.parseDateTime("2024-05-17"));
        assertThrows(IllegalArgumentException.class, () -> DateTimeUtils.format(SAMPLE_DATE, " "));
    }

    @Test
    void patternIsValidatedEvenWhenValueIsNull() {
        // 否则同一个 pattern 笔误只在日期非空时才暴露，问题会被延后到线上
        assertThrows(IllegalArgumentException.class, () -> DateTimeUtils.format((LocalDate) null, " "));
        assertThrows(IllegalArgumentException.class, () -> DateTimeUtils.format((LocalDateTime) null, " "));
        // pattern 合法时，null 值仍返回 null（展示类方法的既有契约）
        assertNull(DateTimeUtils.format((LocalDate) null, "yyyy-MM-dd"));
        assertNull(DateTimeUtils.format((LocalDateTime) null, "yyyy-MM-dd HH:mm"));
    }

    @Test
    void unicodeWhitespaceCountsAsBlank() {
        // 契约是“空白输入返回 null”；全角空格与不换行空格同样是空白，不能退化成抛异常。
        assertNull(DateTimeUtils.parseDate("\u3000"));
        assertNull(DateTimeUtils.parseDate("\u00A0"));
        assertNull(DateTimeUtils.parseDateTime(" \u3000\u00A0 "));
        assertThrows(IllegalArgumentException.class, () -> DateTimeUtils.format(SAMPLE_DATE, "\u3000"));
    }

    @Test
    void parsesValuesPaddedWithUnicodeWhitespace() {
        assertEquals(SAMPLE_DATE, DateTimeUtils.parseDate("\u3000 2024-05-17 \u00A0"));
        assertEquals(SAMPLE_DATE_TIME,
                DateTimeUtils.parseDateTime("\u3000 2024-05-17 09:08:07 \u00A0"));
        assertEquals(SAMPLE_DATE, DateTimeUtils.parseDate("\u3000" + "2024-05-17", "yyyy-MM-dd"));
        assertEquals(LocalDateTime.of(2024, 5, 17, 9, 8),
                DateTimeUtils.parseDateTime(" 2024/05/17 09:08 ", "yyyy/MM/dd HH:mm"));
    }

    @Test
    void customPatternKeepsQuotedLiterals() {
        assertEquals("2024年05月17日", DateTimeUtils.format(SAMPLE_DATE, "yyyy'年'MM'月'dd'日'"));
    }

    @Test
    void dayBoundaries() {
        assertEquals(LocalDateTime.of(2024, 5, 17, 0, 0), DateTimeUtils.startOfDay(SAMPLE_DATE));
        assertEquals(SAMPLE_DATE.atTime(LocalTime.MAX), DateTimeUtils.endOfDay(SAMPLE_DATE));
    }

    @Test
    void calendarPeriods() {
        assertEquals(LocalDate.of(2024, 5, 13), DateTimeUtils.startOfWeek(SAMPLE_DATE));
        assertEquals(LocalDate.of(2024, 5, 19), DateTimeUtils.endOfWeek(SAMPLE_DATE));
        assertEquals(LocalDate.of(2024, 5, 1), DateTimeUtils.firstDayOfMonth(SAMPLE_DATE));
        assertEquals(LocalDate.of(2024, 5, 31), DateTimeUtils.lastDayOfMonth(SAMPLE_DATE));
        assertEquals(LocalDate.of(2024, 2, 1),
                DateTimeUtils.firstDayOfMonth(LocalDate.of(2024, 2, 20)));
        assertEquals(LocalDate.of(2024, 2, 29),
                DateTimeUtils.lastDayOfMonth(LocalDate.of(2024, 2, 20)));
        assertEquals(LocalDate.of(2024, 4, 1), DateTimeUtils.firstDayOfQuarter(SAMPLE_DATE));
        assertEquals(LocalDate.of(2024, 6, 30), DateTimeUtils.lastDayOfQuarter(SAMPLE_DATE));
        assertEquals(LocalDate.of(2024, 1, 1), DateTimeUtils.firstDayOfHalfYear(SAMPLE_DATE));
        assertEquals(LocalDate.of(2024, 6, 30), DateTimeUtils.lastDayOfHalfYear(SAMPLE_DATE));
        assertEquals(LocalDate.of(2024, 7, 1),
                DateTimeUtils.firstDayOfHalfYear(LocalDate.of(2024, 10, 1)));
        assertEquals(LocalDate.of(2024, 12, 31),
                DateTimeUtils.lastDayOfHalfYear(LocalDate.of(2024, 10, 1)));
    }

    @Test
    void coversRemainingQuarterAndHalfYearBoundaries() {
        assertEquals(LocalDate.of(2024, 1, 1), DateTimeUtils.firstDayOfQuarter(LocalDate.of(2024, 2, 15)));
        assertEquals(LocalDate.of(2024, 3, 31), DateTimeUtils.lastDayOfQuarter(LocalDate.of(2024, 2, 15)));
        assertEquals(LocalDate.of(2024, 10, 1), DateTimeUtils.firstDayOfQuarter(LocalDate.of(2024, 12, 31)));
        assertEquals(LocalDate.of(2024, 12, 31), DateTimeUtils.lastDayOfQuarter(LocalDate.of(2024, 12, 31)));
        assertEquals(LocalDate.of(2024, 1, 1), DateTimeUtils.firstDayOfHalfYear(LocalDate.of(2024, 6, 30)));
        assertEquals(LocalDate.of(2024, 6, 30), DateTimeUtils.lastDayOfHalfYear(LocalDate.of(2024, 6, 30)));
        assertEquals(LocalDate.of(2024, 7, 1), DateTimeUtils.firstDayOfHalfYear(LocalDate.of(2024, 7, 1)));
        assertEquals(LocalDate.of(2024, 12, 31), DateTimeUtils.lastDayOfHalfYear(LocalDate.of(2024, 7, 1)));
    }

    @Test
    void ageAndDayCounting() {
        assertEquals(23, DateTimeUtils.age(LocalDate.of(2000, 2, 29), LocalDate.of(2024, 2, 28)));
        assertEquals(24, DateTimeUtils.age(LocalDate.of(2000, 2, 29), LocalDate.of(2024, 2, 29)));
        // null 不再静默返回 null：无法计算与"算出来是 0 岁"必须区分开
        assertThrows(NullPointerException.class, () -> DateTimeUtils.age(null, LocalDate.of(2024, 1, 1)));
        assertThrows(NullPointerException.class, () -> DateTimeUtils.age(LocalDate.of(2024, 1, 1), null));
        assertThrows(IllegalArgumentException.class,
                () -> DateTimeUtils.age(LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 1)));

        assertEquals(7, DateTimeUtils.daysInclusive(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 7)));
        assertEquals(1, DateTimeUtils.fullWeeks(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 7)));
        assertEquals(1, DateTimeUtils.fullWeeks(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 13)));
        // 闭区间最小合法天数是 1：参数写反必须报错，而不是静默返回 0
        IllegalArgumentException reversed = assertThrows(IllegalArgumentException.class,
                () -> DateTimeUtils.daysInclusive(LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 1)));
        assertTrue(reversed.getMessage().contains("2024-01-02"), reversed.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> DateTimeUtils.fullWeeks(LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 1)));
        assertEquals(0, DateTimeUtils.age(LocalDate.of(2024, 5, 17), LocalDate.of(2024, 5, 17)));
        assertThrows(ArithmeticException.class,
                () -> DateTimeUtils.daysInclusive(LocalDate.MIN, LocalDate.MAX));
    }
}
