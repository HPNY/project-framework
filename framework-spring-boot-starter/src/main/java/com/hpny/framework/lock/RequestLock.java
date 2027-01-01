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
 * <p>需要至少一个 {@link RequestKeyParam} 用于生成锁维度，例如提交人、业务主键；
 * 锁 key 由 {@link RequestLockKeyGenerator} 生成，形如 {@code prefix:v2:SimpleClassName.method:sha256hex}。
 * 锁<b>不自动续期也不可重入</b>：{@code expire} 必须覆盖正常执行耗时，否则方法执行超过
 * TTL 后可能被并发进入；嵌套调用同一把锁会自锁直到 TTL 过期。</p>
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
     *
     * <p>锁 key 已改为规范化编码 + SHA-256 摘要，不再拼接原始参数值；该属性仅为兼容旧配置保留，
     * 不参与 key 生成。</p>
     */
    String delimiter() default "&";
}
