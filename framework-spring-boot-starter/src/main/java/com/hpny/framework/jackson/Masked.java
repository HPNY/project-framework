package com.hpny.framework.jackson;

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 在<b>序列化输出</b>时脱敏字段值。
 *
 * <p>与 {@code LogSanitizer} 的分工不同：它保护的是<b>日志</b>，按字段名整值替换；
 * 本注解保护的是<b>接口响应</b>——当实体直接作为响应体返回、而调用方又不该看到完整值时，
 * 用它比在每个 Controller 手写"先拷贝再置空"要可靠，也不会漏。</p>
 *
 * <p>脱敏发生在序列化阶段，<b>不修改原对象的值</b>，因此同一个实体仍可用于持久化。</p>
 *
 * <pre>{@code
 * public class UserView {
 *     private String username;
 *
 *     @Masked(MaskType.MOBILE)
 *     private String mobile;
 *
 *     @Masked(MaskType.ID_CARD)
 *     private String idCard;
 *
 *     @Masked
 *     private String password;
 * }
 * }</pre>
 */
@Target({ElementType.FIELD, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@JacksonAnnotationsInside
@JsonSerialize(using = MaskedSerializer.class)
public @interface Masked {

    /**
     * 脱敏方式。默认整值打码，适用于口令、令牌一类不该外泄任何字符的值。
     *
     * @return 脱敏方式
     */
    MaskType value() default MaskType.ALL;
}
