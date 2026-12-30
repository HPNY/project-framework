package com.hpny.framework.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明式校验证件号码。让入参 DTO 直接表达"这里必须是合法证件号"，
 * 而不必在每个 Service 里手写 {@code if (!IdCardUtils.isValid(x)) throw ...}。
 *
 * <p>只校验<b>格式与结构</b>（行政区划码、出生日期、MOD 11-2 校验位），
 * <b>不能核验真伪</b>——真实性必须由第三方实名核验接口保证。</p>
 *
 * <p>支持居民身份证（15/18 位）与港澳台居民居住证（18 位，地址码 81/82/83），
 * 规则与 {@link com.hpny.framework.core.util.IdCardUtils} 完全一致。</p>
 *
 * <pre>{@code
 * public class PatientRequest {
 *     @NotBlank
 *     @IdCardValid
 *     private String idCard;
 * }
 * }</pre>
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.METHOD, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Constraint(validatedBy = IdCardValidConstraint.class)
public @interface IdCardValid {

    /**
     * 是否放行 {@code null} 与空白字符串，默认放行。
     *
     * <p>设为 {@code false} 后 <b>null 与空白都会被拒绝</b>，此时它同时承担非空校验，
     * 不需要再叠加 {@link jakarta.validation.constraints.NotBlank}。注意这偏离了
     * "Bean Validation 中 null 恒为合法" 的惯例，但符合 {@code allowBlank} 的直观含义。</p>
     *
     * @return 放行 {@code null} 与空白返回 {@code true}
     */
    boolean allowBlank() default true;

    /**
     * 校验失败时的提示信息。
     *
     * @return 提示信息模板
     */
    String message() default "证件号码格式不正确";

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
