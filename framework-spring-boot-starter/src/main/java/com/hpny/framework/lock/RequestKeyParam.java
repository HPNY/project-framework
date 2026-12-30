package com.hpny.framework.lock;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记参与生成 {@link RequestLock} 锁 key 的方法参数或参数对象字段。
 */
@Target({ElementType.PARAMETER, ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequestKeyParam {

    /**
     * 参与 key 的名称；为空时使用参数名或字段名。
     */
    String value() default "";
}
