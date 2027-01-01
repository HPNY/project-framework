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

    /**
     * 成功路径的日志级别，默认 {@link Level#INFO}；可针对单个接口或类单独配置。
     *
     * <p>当对应级别的日志未开启时，不再执行参数与返回值的脱敏序列化，避免无效开销。
     * 失败路径不受此级别影响：HTTP 状态码小于 500 的业务异常记 WARN，
     * 5xx 业务异常与非预期异常记 ERROR。</p>
     */
    Level level() default Level.INFO;

    /** 成功路径可用的日志级别。 */
    enum Level {
        TRACE, DEBUG, INFO, WARN
    }
}
