package com.hpny.framework.lock;

import com.hpny.framework.web.BusinessException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RequestLockAspectTest {

    private StringRedisTemplate template;
    private ValueOperations<String, String> valueOps;
    private RequestLockAspect aspect;
    private ProceedingJoinPoint joinPoint;
    private Method method;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        template = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(valueOps);
        aspect = new RequestLockAspect(template);

        method = DemoService.class.getDeclaredMethod("submit", String.class);
        joinPoint = mock(ProceedingJoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.getMethod()).thenReturn(method);
        when(joinPoint.getArgs()).thenReturn(new Object[]{"user-1"});
    }

    @Test
    void acquiresLockInvokesMethodAndReleasesWithLua() throws Throwable {
        RequestLock annotation = method.getAnnotation(RequestLock.class);
        when(valueOps.setIfAbsent(anyString(), anyString(), eq(5L), eq(TimeUnit.SECONDS))).thenReturn(true);
        when(joinPoint.proceed()).thenReturn("done");

        Object result = aspect.interceptor(joinPoint, annotation);

        assertEquals("done", result);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).setIfAbsent(keyCaptor.capture(), anyString(), eq(5L), eq(TimeUnit.SECONDS));
        String lockKey = keyCaptor.getValue();
        assertTrue(lockKey.matches("demo:v2:DemoService\\.submit:[0-9a-f]{64}"),
                "锁 key 应为 prefix:v2:Class.method:sha256 格式: " + lockKey);
        assertFalse(lockKey.contains("user-1"));
        verify(template).execute(any(), anyList(), anyString());
    }

    @Test
    void rejectsConcurrentRequestWithoutInvokingMethod() throws Throwable {
        RequestLock annotation = method.getAnnotation(RequestLock.class);
        when(valueOps.setIfAbsent(anyString(), anyString(), eq(5L), eq(TimeUnit.SECONDS))).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> aspect.interceptor(joinPoint, annotation));

        assertEquals("10429", ex.getCode());
        assertEquals(429, ex.getHttpStatus());
        verify(joinPoint, never()).proceed();
        verify(template, never()).execute(any(), anyList(), anyString());
    }

    @Test
    void releasesLockWhenMethodThrows() throws Throwable {
        RequestLock annotation = method.getAnnotation(RequestLock.class);
        when(valueOps.setIfAbsent(anyString(), anyString(), eq(5L), eq(TimeUnit.SECONDS))).thenReturn(true);
        IllegalStateException failure = new IllegalStateException("boom");
        when(joinPoint.proceed()).thenThrow(failure);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> aspect.interceptor(joinPoint, annotation));

        assertEquals(failure, thrown);
        verify(template).execute(any(), anyList(), anyString());
    }

    @Test
    void releaseFailureDoesNotOverrideBusinessResult() throws Throwable {
        RequestLock annotation = method.getAnnotation(RequestLock.class);
        when(valueOps.setIfAbsent(anyString(), anyString(), eq(5L), eq(TimeUnit.SECONDS))).thenReturn(true);
        when(joinPoint.proceed()).thenReturn("done");
        doThrow(new IllegalStateException("redis down")).when(template).execute(any(), anyList(), anyString());

        Object result = aspect.interceptor(joinPoint, annotation);

        assertEquals("done", result);
    }

    @Test
    void rejectsBlankPrefix() throws Throwable {
        Method blankPrefixMethod = DemoService.class.getDeclaredMethod("noPrefix", String.class);
        when(((MethodSignature) joinPoint.getSignature()).getMethod()).thenReturn(blankPrefixMethod);
        RequestLock annotation = blankPrefixMethod.getAnnotation(RequestLock.class);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> aspect.interceptor(joinPoint, annotation));

        assertEquals(400, ex.getHttpStatus());
        verify(valueOps, never()).setIfAbsent(anyString(), anyString(), eq(5L), eq(TimeUnit.SECONDS));
    }

    @Test
    void rejectsZeroExpireBeforeTouchingRedis() throws Throwable {
        Method zeroExpireMethod = DemoService.class.getDeclaredMethod("zeroExpire", String.class);
        when(((MethodSignature) joinPoint.getSignature()).getMethod()).thenReturn(zeroExpireMethod);
        RequestLock annotation = zeroExpireMethod.getAnnotation(RequestLock.class);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> aspect.interceptor(joinPoint, annotation));

        assertEquals(400, ex.getHttpStatus());
        verify(valueOps, never()).setIfAbsent(anyString(), anyString(), anyLong(), any());
        verify(joinPoint, never()).proceed();
    }

    @Test
    void rejectsSubMillisecondExpireBeforeTouchingRedis() throws Throwable {
        Method nanoExpireMethod = DemoService.class.getDeclaredMethod("nanoExpire", String.class);
        when(((MethodSignature) joinPoint.getSignature()).getMethod()).thenReturn(nanoExpireMethod);
        RequestLock annotation = nanoExpireMethod.getAnnotation(RequestLock.class);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> aspect.interceptor(joinPoint, annotation));

        assertEquals(400, ex.getHttpStatus());
        verify(valueOps, never()).setIfAbsent(anyString(), anyString(), anyLong(), any());
        verify(joinPoint, never()).proceed();
    }

    @Test
    void treatsNullAcquireResultAsNotAcquired() throws Throwable {
        RequestLock annotation = method.getAnnotation(RequestLock.class);
        when(valueOps.setIfAbsent(anyString(), anyString(), eq(5L), eq(TimeUnit.SECONDS))).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> aspect.interceptor(joinPoint, annotation));

        assertEquals("10429", ex.getCode());
        verify(joinPoint, never()).proceed();
        verify(template, never()).execute(any(), anyList(), anyString());
    }

    @Test
    void honorsConfiguredTimeUnitAndReleasesWithAcquiredLockValue() throws Throwable {
        Method milliExpireMethod = DemoService.class.getDeclaredMethod("milliExpire", String.class);
        when(((MethodSignature) joinPoint.getSignature()).getMethod()).thenReturn(milliExpireMethod);
        RequestLock annotation = milliExpireMethod.getAnnotation(RequestLock.class);
        when(valueOps.setIfAbsent(anyString(), anyString(), eq(30L), eq(TimeUnit.MILLISECONDS)))
                .thenReturn(true);
        when(joinPoint.proceed()).thenReturn("done");

        Object result = aspect.interceptor(joinPoint, annotation);

        assertEquals("done", result);
        ArgumentCaptor<String> lockValueCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).setIfAbsent(anyString(), lockValueCaptor.capture(), eq(30L),
                eq(TimeUnit.MILLISECONDS));
        ArgumentCaptor<Object> scriptArgCaptor = ArgumentCaptor.forClass(Object.class);
        verify(template).execute(any(), anyList(), scriptArgCaptor.capture());
        assertEquals(lockValueCaptor.getValue(), scriptArgCaptor.getValue());
    }

    @Test
    void acquireFailurePropagatesWithoutInvokingMethodOrReleasing() throws Throwable {
        RequestLock annotation = method.getAnnotation(RequestLock.class);
        when(valueOps.setIfAbsent(anyString(), anyString(), eq(5L), eq(TimeUnit.SECONDS)))
                .thenThrow(new IllegalStateException("redis down"));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> aspect.interceptor(joinPoint, annotation));

        assertEquals("redis down", ex.getMessage());
        verify(joinPoint, never()).proceed();
        verify(template, never()).execute(any(), anyList(), anyString());
    }

    static class DemoService {
        @RequestLock(prefix = "demo")
        void submit(@RequestKeyParam("userId") String userId) {
        }

        @RequestLock
        void noPrefix(@RequestKeyParam("userId") String userId) {
        }

        @RequestLock(prefix = "demo", expire = 0)
        void zeroExpire(@RequestKeyParam("userId") String userId) {
        }

        @RequestLock(prefix = "demo", expire = 1, timeUnit = TimeUnit.NANOSECONDS)
        void nanoExpire(@RequestKeyParam("userId") String userId) {
        }

        @RequestLock(prefix = "demo", expire = 30, timeUnit = TimeUnit.MILLISECONDS)
        void milliExpire(@RequestKeyParam("userId") String userId) {
        }
    }
}
