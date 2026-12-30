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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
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
        assertTrue(keyCaptor.getValue().startsWith("demo:DemoService.submit:userId=user-1"));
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

    static class DemoService {
        @RequestLock(prefix = "demo")
        void submit(@RequestKeyParam("userId") String userId) {
        }

        @RequestLock
        void noPrefix(@RequestKeyParam("userId") String userId) {
        }
    }
}
