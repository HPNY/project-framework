package com.hpny.framework.logging;

import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

import java.util.Map;

/**
 * 跨线程池透传 SLF4J MDC（如 {@code traceId}）的 {@link TaskDecorator}。
 *
 * <p>提交任务时捕获当前线程的 MDC 副本，在目标线程执行前写入；任务结束后恢复目标线程原有的
 * MDC，避免线程复用导致上下文串号。自动装配会注册该 Bean，Spring Boot 会自动把它应用到
 * 默认的 {@code ThreadPoolTaskExecutor}（{@code @Async} 默认使用），因此异步任务日志仍保留
 * 请求的 {@code traceId}。自定义线程池请手动 {@code executor.setTaskDecorator(new MdcTaskDecorator())}。</p>
 */
public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        Map<String, String> captured = MDC.getCopyOfContextMap();
        return () -> {
            Map<String, String> previous = MDC.getCopyOfContextMap();
            try {
                if (captured == null) {
                    MDC.clear();
                } else {
                    MDC.setContextMap(captured);
                }
                runnable.run();
            } finally {
                if (previous == null) {
                    MDC.clear();
                } else {
                    MDC.setContextMap(previous);
                }
            }
        };
    }
}
