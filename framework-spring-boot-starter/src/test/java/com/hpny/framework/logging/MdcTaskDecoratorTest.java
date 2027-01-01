package com.hpny.framework.logging;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MdcTaskDecoratorTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void propagatesCapturedMdcAndRestoresWorkerContextAfterRun() throws Exception {
        MDC.put("traceId", "trace-123");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(() -> MDC.put("traceId", "worker-old")).get(5, TimeUnit.SECONDS);

            MdcTaskDecorator decorator = new MdcTaskDecorator();
            AtomicReference<String> seen = new AtomicReference<>();
            pool.submit(decorator.decorate(() -> seen.set(MDC.get("traceId")))).get(5, TimeUnit.SECONDS);

            assertEquals("trace-123", seen.get());
            assertEquals("worker-old",
                    pool.submit(() -> MDC.get("traceId")).get(5, TimeUnit.SECONDS));
            assertEquals("trace-123", MDC.get("traceId"));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void clearsWorkerMdcWhenSubmitterHasNoContextAndRestoresAfterRun() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(() -> MDC.put("traceId", "worker-old")).get(5, TimeUnit.SECONDS);

            MdcTaskDecorator decorator = new MdcTaskDecorator();
            AtomicReference<String> seen = new AtomicReference<>();
            pool.submit(decorator.decorate(() -> seen.set(MDC.get("traceId")))).get(5, TimeUnit.SECONDS);

            assertNull(seen.get());
            assertEquals("worker-old",
                    pool.submit(() -> MDC.get("traceId")).get(5, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void capturesContextAtDecorateTimeNotAtRunTime() throws Exception {
        MDC.put("traceId", "at-decorate");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            MdcTaskDecorator decorator = new MdcTaskDecorator();
            AtomicReference<String> seen = new AtomicReference<>();
            Runnable decorated = decorator.decorate(() -> seen.set(MDC.get("traceId")));
            MDC.put("traceId", "changed-later");

            pool.submit(decorated).get(5, TimeUnit.SECONDS);

            assertEquals("at-decorate", seen.get());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void restoresWorkerContextWhenTaskThrows() throws Exception {
        MDC.put("traceId", "trace-123");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(() -> MDC.put("traceId", "worker-old")).get(5, TimeUnit.SECONDS);
            MdcTaskDecorator decorator = new MdcTaskDecorator();
            Runnable failing = decorator.decorate(() -> {
                throw new IllegalStateException("task failed");
            });

            assertThrows(ExecutionException.class, () -> pool.submit(failing).get(5, TimeUnit.SECONDS));

            assertEquals("worker-old",
                    pool.submit(() -> MDC.get("traceId")).get(5, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }
}
