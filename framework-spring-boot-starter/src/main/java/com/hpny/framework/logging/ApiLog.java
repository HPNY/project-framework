package com.hpny.framework.logging;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记需要记录接口访问日志的类或方法。
 *
 * <p>日志只记录脱敏后的参数与返回值，不记录请求头、令牌、文件内容或流对象。
 * 切面只匹配带本注解的方法或类，<b>不会</b>按包名拦截全部接口。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ApiLog {

    /**
     * 是否记录参数，优先级低于全局 {@code framework.logging.api.log-args}。
     */
    boolean args() default true;

    /**
     * 是否记录返回值，优先级低于全局 {@code framework.logging.api.log-result}。
     */
    boolean result() default true;
}
