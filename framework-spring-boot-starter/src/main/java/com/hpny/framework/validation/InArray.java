package com.hpny.framework.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 限定字符串取值必须落在给定集合内，适用于状态、类型、排序字段等枚举式入参。
 *
 * <p>与直接写 {@code @Pattern(regexp = "A|B|C")} 相比，它把取值与校验读法分开，
 * 报错信息也更直观；与自定义枚举校验器相比，它不需要为每个字段写一个 Validator。</p>
 *
 * <p><b>null 与空白</b>：默认都放行（Bean Validation 的常规做法，此时需要必填请叠加
 * {@link jakarta.validation.constraints.NotBlank}）。把 {@link #allowBlank()} 设为
 * {@code false} 后，<b>null 与空白字符串都会被拒绝</b>——此时它同时承担了非空校验，
 * 不需要再叠加 {@code @NotBlank}。</p>
 *
 * <pre>{@code
 * @InArray(values = {"ASC", "DESC"})
 * private String sortOrder = "ASC";
 *
 * @NotBlank
 * @InArray(values = {"A", "B"}, allowBlank = false)
 * private String status;
 * }</pre>
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.METHOD, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Constraint(validatedBy = InArrayConstraint.class)
public @interface InArray {

    /**
     * 允许的取值。至少需要一个，否则启动时会因集合为空而拒绝所有非空输入。
     *
     * @return 允许的取值数组
     */
    String[] values();

    /**
     * 是否在比较时忽略大小写。
     *
     * @return 忽略大小写返回 {@code true}
     */
    boolean ignoreCase() default false;

    /**
     * 是否放行 {@code null} 与空白字符串，默认放行。设为 {@code false} 时两者都会被拒绝。
     *
     * @return 放行 {@code null} 与空白返回 {@code true}
     */
    boolean allowBlank() default true;

    /**
     * 校验失败时的提示信息。
     *
     * @return 提示信息模板
     */
    String message() default "必须是指定值之一";

    /**
     * 校验分组。
     *
     * @return 分组数组
     */
    Class<?>[] groups() default {};

    /**
     * 校验载荷。
     *
     * @return 载荷数组
     */
    Class<? extends Payload>[] payload() default {};
}
