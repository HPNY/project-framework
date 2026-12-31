package com.hpny.framework.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.slf4j.LoggerFactory;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApiLogAspectTest {

    public static class LoggedService {

        @ApiLog(level = ApiLog.Level.DEBUG)
        public String debugEndpoint(String value) {
            return "debug:" + value;
        }

        @ApiLog
        public String infoEndpoint(String value) {
            return "info:" + value;
        }

        @ApiLog(level = ApiLog.Level.WARN, args = false, result = false)
        public String warnEndpoint() {
            return "warn";
        }
    }

    private Logger aspectLogger;
    private ListAppender<ILoggingEvent> appender;
    private LogSanitizer sanitizer;
    private LoggedService service;

    @BeforeEach
    void setUp() {
        sanitizer = mock(LogSanitizer.class);
        when(sanitizer.sanitizeArguments(Mockito.any(Object[].class))).thenReturn("[args]");
        when(sanitizer.sanitize(any())).thenReturn("\"result\"");

        ApiLogAspect aspect = new ApiLogAspect(sanitizer, new FrameworkLogProperties());
        AspectJProxyFactory factory = new AspectJProxyFactory(new LoggedService());
        factory.setProxyTargetClass(true);
        factory.addAspect(aspect);
        service = factory.getProxy();

        aspectLogger = (Logger) LoggerFactory.getLogger(ApiLogAspect.class);
        appender = new ListAppender<>();
        appender.start();
        aspectLogger.setAdditive(false);
        aspectLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        aspectLogger.detachAppender(appender);
        appender.stop();
        aspectLogger.setAdditive(true);
    }

    @Test
    void debugEndpointSkipsSerializationAndLoggingWhenDebugIsDisabled() {
        aspectLogger.setLevel(Level.INFO);

        assertEquals("debug:x", service.debugEndpoint("x"));

        assertTrue(appender.list.isEmpty());
        verify(sanitizer, never()).sanitizeArguments(Mockito.any(Object[].class));
        verify(sanitizer, never()).sanitize(any());
    }

    @Test
    void debugEndpointLogsAtDebugWhenEnabled() {
        aspectLogger.setLevel(Level.DEBUG);

        assertEquals("debug:x", service.debugEndpoint("x"));

        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals(Level.DEBUG, event.getLevel());
        assertTrue(event.getFormattedMessage().contains("api_call outcome=success"));
        verify(sanitizer).sanitizeArguments(Mockito.any(Object[].class));
        verify(sanitizer).sanitize(any());
    }

    @Test
    void defaultAnnotationKeepsInfoLevel() {
        aspectLogger.setLevel(Level.DEBUG);

        assertEquals("info:y", service.infoEndpoint("y"));

        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals(Level.INFO, event.getLevel());
        assertTrue(event.getFormattedMessage().contains("args=[args]"));
    }

    @Test
    void warnLevelAndDisabledArgsAndResultSkipSanitization() {
        aspectLogger.setLevel(Level.INFO);

        assertEquals("warn", service.warnEndpoint());

        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals(Level.WARN, event.getLevel());
        String message = event.getFormattedMessage();
        assertTrue(message.contains("args=[disabled]"), message);
        assertTrue(message.contains("result=[disabled]"), message);
        verify(sanitizer, never()).sanitizeArguments(Mockito.any(Object[].class));
        verify(sanitizer, never()).sanitize(any());
    }
}
