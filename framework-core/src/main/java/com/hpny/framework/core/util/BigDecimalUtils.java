package com.hpny.framework.core.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 精确小数运算工具。
 *
 * <p>所有 double 入参都通过 {@link BigDecimal#valueOf(double)} 转换，避免
 * {@code new BigDecimal(double)} 带来的二进制浮点误差。推荐新代码优先使用
 * {@link BigDecimal} 重载。</p>
 *
 * <p>来源：四个工作区中的 {@code BigDecimalUtils}，仅保留通用数值运算，
 * 移除 URR、spKt/V、透析充分性等医疗业务公式。</p>
 */
public final class BigDecimalUtils {

    /** 默认除法精度：小数点后 10 位。 */
    public static final int DEFAULT_DIVISION_SCALE = 10;

    private BigDecimalUtils() {
    }

    public static BigDecimal add(BigDecimal dividend, BigDecimal addend) {
        return require(dividend, "dividend").add(require(addend, "addend"));
    }

    public static BigDecimal sub(BigDecimal minuend, BigDecimal subtrahend) {
        return require(minuend, "minuend").subtract(require(subtrahend, "subtrahend"));
    }

    public static BigDecimal mul(BigDecimal multiplicand, BigDecimal multiplier) {
        return require(multiplicand, "multiplicand").multiply(require(multiplier, "multiplier"));
    }

    /**
     * 精确除法，默认保留小数点后 10 位，四舍五入。
     */
    public static BigDecimal div(BigDecimal dividend, BigDecimal divisor) {
        return div(dividend, divisor, DEFAULT_DIVISION_SCALE);
    }

    /**
     * 精确除法，结果四舍五入到指定小数位。
     *
     * @throws ArithmeticException 除数为 0
     */
    public static BigDecimal div(BigDecimal dividend, BigDecimal divisor, int scale) {
        requireScale(scale);
        require(dividend, "dividend");
        require(divisor, "divisor");
        if (divisor.compareTo(BigDecimal.ZERO) == 0) {
            throw new ArithmeticException("除数不能为 0");
        }
        return dividend.divide(divisor, scale, RoundingMode.HALF_UP);
    }

    /**
     * 四舍五入到指定小数位。
     */
    public static BigDecimal round(BigDecimal value, int scale) {
        requireScale(scale);
        return require(value, "value").setScale(scale, RoundingMode.HALF_UP);
    }

    public static double add(double v1, double v2) {
        return add(BigDecimal.valueOf(v1), BigDecimal.valueOf(v2)).doubleValue();
    }

    public static double sub(double v1, double v2) {
        return sub(BigDecimal.valueOf(v1), BigDecimal.valueOf(v2)).doubleValue();
    }

    public static double mul(double v1, double v2) {
        return mul(BigDecimal.valueOf(v1), BigDecimal.valueOf(v2)).doubleValue();
    }

    public static double div(double v1, double v2) {
        return div(BigDecimal.valueOf(v1), BigDecimal.valueOf(v2)).doubleValue();
    }

    public static double div(double v1, double v2, int scale) {
        return div(BigDecimal.valueOf(v1), BigDecimal.valueOf(v2), scale).doubleValue();
    }

    public static double round(double value, int scale) {
        return round(BigDecimal.valueOf(value), scale).doubleValue();
    }

    /**
     * 计算百分比数值（不含百分号），例如 1 / 3、保留两位小数返回 33.33。
     */
    public static BigDecimal percent(long numerator, long denominator, int scale) {
        requireScale(scale);
        if (denominator == 0L) {
            throw new ArithmeticException("分母不能为 0");
        }
        return BigDecimal.valueOf(numerator)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), scale, RoundingMode.HALF_UP);
    }

    /**
     * 计算百分比文本（含百分号），例如 1 / 3、保留两位小数返回 "33.33%"。
     */
    public static String percentText(long numerator, long denominator, int scale) {
        return percent(numerator, denominator, scale).toPlainString() + "%";
    }

    /**
     * 解析十进制数字字符串；空白输入返回 {@code null}，非法格式抛出
     * {@link NumberFormatException}。
     */
    public static BigDecimal parse(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return new BigDecimal(trimmed);
    }

    private static void requireScale(int scale) {
        if (scale < 0) {
            throw new IllegalArgumentException("scale 不能小于 0");
        }
    }

    private static BigDecimal require(BigDecimal value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " 不能为 null");
        }
        return value;
    }
}
