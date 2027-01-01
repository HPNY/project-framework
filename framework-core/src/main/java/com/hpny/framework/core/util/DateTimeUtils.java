package com.hpny.framework.core.util;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 基于 Java 8 时间 API 的日期时间工具。
 *
 * <p>解析采用 {@link ResolverStyle#STRICT}：非法日期（如 {@code 2024-02-30}）会抛
 * {@link java.time.format.DateTimeParseException}，而不是被静默纠正；空白输入统一返回
 * {@code null}。如何兜底由调用方决定。</p>
 */
public final class DateTimeUtils {

    public static final String DATE = "yyyy-MM-dd";
    public static final String DATE_MONTH = "yyyy-MM";
    public static final String DATE_TIME = "yyyy-MM-dd HH:mm:ss";
    public static final String TIME = "HHmmss";
    public static final String TIME_WITH_COLON = "HH:mm:ss";
    public static final String TIME_WITHOUT_SECOND = "HH:mm";
    public static final String DATE_TIME_WITHOUT_SECONDS = "yyyy-MM-dd HH:mm";
    public static final String JAVA8_TIME = "yyyyMMddHHmmss";

    /**
     * 按 pattern 缓存格式化器，避免在批量解析时反复编译 pattern。
     *
     * <p>必须声明在下面两个常量<b>之前</b>：静态字段按声明顺序初始化，而这两个常量初始化时
     * 就会调用 {@link #formatter(String)} 来使用它。顺序写反会在类初始化阶段抛 NPE。</p>
     */
    private static final ConcurrentMap<String, DateTimeFormatter> FORMATTER_CACHE = new ConcurrentHashMap<>();

    private static final DateTimeFormatter DATE_FORMATTER = formatter(DATE);
    private static final DateTimeFormatter DATE_TIME_FORMATTER = formatter(DATE_TIME);

    private DateTimeUtils() {
    }

    public static String formatDate(LocalDate date) {
        return date == null ? null : date.format(DATE_FORMATTER);
    }

    public static String formatDateTime(LocalDateTime dateTime) {
        return dateTime == null ? null : dateTime.format(DATE_TIME_FORMATTER);
    }

    /**
     * 按指定 pattern 格式化日期。
     *
     * <p>pattern 会<b>先</b>校验、再判断日期是否为 {@code null}。否则
     * {@code format(null, "非法 pattern")} 会静默返回 {@code null}，而同一个笔误在日期非空时
     * 才报错——"是否校验"取决于一个无关入参，问题会被延后暴露。</p>
     *
     * @param date    待格式化日期，可为 {@code null}
     * @param pattern 日期格式，不能为空白
     * @return 格式化结果；{@code date} 为 {@code null} 时返回 {@code null}
     * @throws IllegalArgumentException pattern 为空
     */
    public static String format(LocalDate date, String pattern) {
        DateTimeFormatter dateFormatter = formatter(pattern);
        return date == null ? null : date.format(dateFormatter);
    }

    /**
     * 按指定 pattern 格式化日期时间。pattern 先校验、再判断入参是否为 {@code null}。
     *
     * @param dateTime 待格式化日期时间，可为 {@code null}
     * @param pattern  日期格式，不能为空白
     * @return 格式化结果；{@code dateTime} 为 {@code null} 时返回 {@code null}
     * @throws IllegalArgumentException pattern 为空
     */
    public static String format(LocalDateTime dateTime, String pattern) {
        DateTimeFormatter timeFormatter = formatter(pattern);
        return dateTime == null ? null : dateTime.format(timeFormatter);
    }

    /**
     * 按 {@code yyyy-MM-dd} 解析日期，空白输入返回 {@code null}。
     */
    public static LocalDate parseDate(String text) {
        return parseDate(text, DATE);
    }

    public static LocalDate parseDate(String text, String pattern) {
        String normalized = CharUtils.strip(text);
        if (normalized == null || normalized.isEmpty()) {
            return null;
        }
        return LocalDate.parse(normalized, formatter(pattern));
    }

    /**
     * 按 {@code yyyy-MM-dd HH:mm:ss} 解析日期时间，空白输入返回 {@code null}。
     */
    public static LocalDateTime parseDateTime(String text) {
        return parseDateTime(text, DATE_TIME);
    }

    public static LocalDateTime parseDateTime(String text, String pattern) {
        String normalized = CharUtils.strip(text);
        if (normalized == null || normalized.isEmpty()) {
            return null;
        }
        return LocalDateTime.parse(normalized, formatter(pattern));
    }

    /**
     * 当天开始时间：00:00:00.000000000。
     */
    public static LocalDateTime startOfDay(LocalDate date) {
        return Objects.requireNonNull(date, "date 不能为 null").atStartOfDay();
    }

    /**
     * 当天结束时间：23:59:59.999999999。若用于 SQL 闭区间查询，
     * 更推荐使用次日零点加 {@code <} 的半开区间。
     */
    public static LocalDateTime endOfDay(LocalDate date) {
        return Objects.requireNonNull(date, "date 不能为 null").atTime(LocalTime.MAX);
    }

    /**
     * 所在周的周一。
     */
    public static LocalDate startOfWeek(LocalDate date) {
        return Objects.requireNonNull(date, "date 不能为 null")
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /**
     * 所在周的周日。
     */
    public static LocalDate endOfWeek(LocalDate date) {
        return Objects.requireNonNull(date, "date 不能为 null")
                .with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
    }

    public static LocalDate firstDayOfMonth(LocalDate date) {
        return Objects.requireNonNull(date, "date 不能为 null").withDayOfMonth(1);
    }

    public static LocalDate lastDayOfMonth(LocalDate date) {
        return Objects.requireNonNull(date, "date 不能为 null")
                .with(TemporalAdjusters.lastDayOfMonth());
    }

    public static LocalDate firstDayOfQuarter(LocalDate date) {
        Objects.requireNonNull(date, "date 不能为 null");
        int quarterStartMonth = ((date.getMonthValue() - 1) / 3) * 3 + 1;
        return LocalDate.of(date.getYear(), quarterStartMonth, 1);
    }

    public static LocalDate lastDayOfQuarter(LocalDate date) {
        Objects.requireNonNull(date, "date 不能为 null");
        int quarterEndMonth = ((date.getMonthValue() - 1) / 3) * 3 + 3;
        return YearMonth.of(date.getYear(), quarterEndMonth).atEndOfMonth();
    }

    public static LocalDate firstDayOfHalfYear(LocalDate date) {
        Objects.requireNonNull(date, "date 不能为 null");
        int month = date.getMonthValue() <= 6 ? 1 : 7;
        return LocalDate.of(date.getYear(), month, 1);
    }

    public static LocalDate lastDayOfHalfYear(LocalDate date) {
        Objects.requireNonNull(date, "date 不能为 null");
        int month = date.getMonthValue() <= 6 ? 6 : 12;
        return YearMonth.of(date.getYear(), month).atEndOfMonth();
    }

    /**
     * 计算截至 {@code onDate} 的周岁。
     *
     * <p>参数为 {@code null} 时抛 {@link NullPointerException}（与 {@link #startOfDay} 等
     * 边界方法一致），而<b>不是</b>返回 {@code null}——"无法计算"和"算出来是 0 岁"是两件不同的
     * 事，静默返回 {@code null} 等于把前者伪装成后者，调用方稍不注意就会把 null 当 0 用。</p>
     *
     * @param birthDate 出生日期，不能为 {@code null}
     * @param onDate    计算截止日期，不能为 {@code null}
     * @return 周岁，非负
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException 出生日期晚于计算日期
     */
    public static int age(LocalDate birthDate, LocalDate onDate) {
        Objects.requireNonNull(birthDate, "birthDate 不能为 null");
        Objects.requireNonNull(onDate, "onDate 不能为 null");
        if (birthDate.isAfter(onDate)) {
            throw new IllegalArgumentException(
                    "birthDate 不能晚于 onDate：birthDate=" + birthDate + ", onDate=" + onDate);
        }
        return Math.toIntExact(ChronoUnit.YEARS.between(birthDate, onDate));
    }

    /**
     * 计算截至今天的周岁。
     *
     * @param birthDate 出生日期，不能为 {@code null}
     * @return 周岁，非负
     * @throws NullPointerException 出生日期为 {@code null}
     */
    public static int age(LocalDate birthDate) {
        return age(birthDate, LocalDate.now());
    }

    /**
     * 包含首尾两天的天数。
     *
     * <p>闭区间的最小合法天数是 1，因此<b>结束日期早于开始日期时直接抛异常</b>，而不是静默
     * 返回 0——0 只能意味着参数写反了，把它伪装成"零天"会让后续除法、日均费用之类的计算
     * 悄悄产出错误结果。</p>
     *
     * @param start 开始日期，不能为 {@code null}
     * @param end   结束日期，不能为 {@code null}
     * @return 天数，至少为 1
     * @throws NullPointerException     任一参数为 {@code null}
     * @throws IllegalArgumentException 结束日期早于开始日期
     * @throws ArithmeticException      天数超出 {@code int} 范围
     */
    public static int daysInclusive(LocalDate start, LocalDate end) {
        Objects.requireNonNull(start, "start 不能为 null");
        Objects.requireNonNull(end, "end 不能为 null");
        if (end.isBefore(start)) {
            throw new IllegalArgumentException(
                    "end 不能早于 start：start=" + start + ", end=" + end);
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1L;
        if (days > Integer.MAX_VALUE) {
            throw new ArithmeticException("天数超出 int 范围：" + days);
        }
        return (int) days;
    }

    /**
     * 区间内可组成的完整周数（按 7 天计）。
     */
    public static int fullWeeks(LocalDate start, LocalDate end) {
        return daysInclusive(start, end) / 7;
    }

    /**
     * 取指定 pattern 的严格解析/格式化器，并按 pattern 缓存。
     *
     * <p>{@link DateTimeFormatter#ofPattern} 需要解析 pattern 并构建 builder，是日期操作里
     * 最重的动作之一。工具类最常见的用法恰恰是在循环里按固定 pattern 批量解析（逐行读
     * Excel/CSV），不缓存会随行数线性放大开销。{@code DateTimeFormatter} 不可变且线程安全，
     * 可以安全缓存。</p>
     *
     * <p>空白校验必须留在 {@code computeIfAbsent} 之前，否则 null key 会抛
     * {@link NullPointerException} 而不是约定的 {@link IllegalArgumentException}。</p>
     */
    private static DateTimeFormatter formatter(String pattern) {
        if (isBlank(pattern)) {
            throw new IllegalArgumentException("pattern 不能为空");
        }
        return FORMATTER_CACHE.computeIfAbsent(pattern, p -> DateTimeFormatter
                .ofPattern(toStrictPattern(p))
                .withResolverStyle(ResolverStyle.STRICT));
    }

    /**
     * {@link ResolverStyle#STRICT} 下 {@code yyyy}（纪元年）需要纪元字段，改用
     * {@code uuuu}（公历年份）以保持常用模式可直接解析；单引号内的字面量保持不变。
     */
    private static String toStrictPattern(String pattern) {
        StringBuilder result = new StringBuilder(pattern.length());
        boolean inLiteral = false;
        for (int i = 0; i < pattern.length(); i++) {
            char ch = pattern.charAt(i);
            if (ch == '\'') {
                inLiteral = !inLiteral;
                result.append(ch);
            } else if (!inLiteral && ch == 'y') {
                result.append('u');
            } else {
                result.append(ch);
            }
        }
        return result.toString();
    }

    /**
     * Unicode 感知的空白判定：除 ASCII 空白外，全角空格（U+3000）与不换行空格（U+00A0）
     * 也算空白，与“空白输入返回 null”的契约保持一致。
     */
    private static boolean isBlank(String value) {
        return CharUtils.isBlank(value);
    }
}
