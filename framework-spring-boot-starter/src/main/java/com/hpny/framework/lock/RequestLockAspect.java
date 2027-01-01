package com.hpny.framework.lock;

import com.hpny.framework.web.BusinessException;
import com.hpny.framework.web.CommonErrorCode;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.UUID;

/**
 * 执行 {@link RequestLock}：SET NX 原子加锁，业务完成后用 Lua 比对锁值再释放。
 *
 * <p>释放失败只记录告警，不覆盖业务结果。锁 TTL 小于业务耗时仍会提前释放，
 * 对强互斥要求高的场景请延长 TTL 或引入看门狗。</p>
 */
@Aspect
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestLockAspect {

    private static final Logger log = LoggerFactory.getLogger(RequestLockAspect.class);
    private static final String RELEASE_LOCK_SCRIPT =
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end";

    private final StringRedisTemplate stringRedisTemplate;
    private final DefaultRedisScript<Long> releaseScript;

    public RequestLockAspect(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.releaseScript = new DefaultRedisScript<>(RELEASE_LOCK_SCRIPT, Long.class);
    }

    @Around("@annotation(requestLock)")
    public Object interceptor(ProceedingJoinPoint joinPoint, RequestLock requestLock) throws Throwable {
        if (!StringUtils.hasText(requestLock.prefix())) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "@RequestLock 的 prefix 不能为空");
        }
        if (requestLock.expire() <= 0) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "@RequestLock 的 expire 必须大于 0");
        }
        if (requestLock.timeUnit().toMillis(requestLock.expire()) <= 0) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST,
                    "@RequestLock 的 expire 换算后必须至少为 1 毫秒");
        }
        String lockKey = RequestLockKeyGenerator.generateKey(joinPoint, requestLock);
        String lockValue = UUID.randomUUID().toString();
        Boolean acquired = stringRedisTemplate.opsForValue()
                .setIfAbsent(lockKey, lockValue, requestLock.expire(), requestLock.timeUnit());
        if (!Boolean.TRUE.equals(acquired)) {
            throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
        }
        try {
            return joinPoint.proceed();
        } finally {
            releaseLock(lockKey, lockValue);
        }
    }

    private void releaseLock(String lockKey, String lockValue) {
        try {
            stringRedisTemplate.execute(releaseScript, Collections.singletonList(lockKey), lockValue);
        } catch (RuntimeException ex) {
            log.warn("释放分布式锁失败, key={}", lockKey, ex);
        }
    }
}
