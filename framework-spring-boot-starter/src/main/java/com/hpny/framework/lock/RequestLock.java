package com.hpny.framework.lock;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.concurrent.TimeUnit;

/**
 * 基于 Redis 的方法级防重提交/互斥锁。
 *
 * <p>来源：Hemodialysis 中的同名注解。需要至少一个 {@link RequestKeyParam}
 * 用于生成锁维度，例如提交人、业务主键。锁过期时间应覆盖正常执行耗时；
 * 本实现不自动续期，方法执行超过 TTL 后可能被并发进入。</p>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequestLock {

    /**
     * Redis key 前缀，不能为空。
     */
    String prefix() default "";

    /**
     * 锁自动过期时间，默认 5 秒。
     */
    long expire() default 5;

    TimeUnit timeUnit() default TimeUnit.SECONDS;

    /**
     * 多个锁参数之间的分隔符。
     */
    String delimiter() default "&";
}
