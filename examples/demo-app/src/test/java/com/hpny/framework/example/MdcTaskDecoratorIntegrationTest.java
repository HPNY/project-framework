package com.hpny.framework.example;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 验证自动装配的 {@code MdcTaskDecorator} 被应用到 Spring Boot 默认的任务执行器：
 * {@code @Async} 方法在其它线程执行时仍能读到调用线程的 traceId。
 */
@SpringBootTest
@Import(MdcTaskDecoratorIntegrationTest.AsyncConfig.class)
class MdcTaskDecoratorIntegrationTest {

    @Autowired
    private AsyncTraceProbe probe;

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void asyncMethodKeepsCallerTraceId() throws Exception {
        MDC.put("traceId", "trace-async-1234");

        assertEquals("trace-async-1234", probe.currentTraceId().get(5, TimeUnit.SECONDS));
    }

    static class AsyncTraceProbe {
        @Async
        public CompletableFuture<String> currentTraceId() {
            return CompletableFuture.completedFuture(MDC.get("traceId"));
        }
    }

    @TestConfiguration
    @EnableAsync
    static class AsyncConfig {
        @Bean
        AsyncTraceProbe asyncTraceProbe() {
            return new AsyncTraceProbe();
        }
    }
}
