package com.hpny.framework.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.security.JwtTokenException;
import com.hpny.framework.web.BusinessException;
import com.hpny.framework.web.CommonErrorCode;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.slf4j.LoggerFactory;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApiLogAspectTest {

    private static final String JWT = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9."
            + "eyJzdWIiOiIxMjM0NTY3ODkwIiwibmFtZSI6IkpvaG4gRG9lIn0."
            + "SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c";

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

        @ApiLog
        public String businessFailureEndpoint() {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "missing");
        }

        @ApiLog
        public String unexpectedFailureEndpoint() {
            // cause 消息使用紧凑 JWT：既验证堆栈保留 cause，也验证其中的凭据被脱敏
            throw new IllegalStateException("unexpected", new IllegalArgumentException("cause-jwt=" + JWT));
        }

        @ApiLog
        public String serverBusinessFailureEndpoint() {
            throw new BusinessException(CommonErrorCode.INTERNAL_ERROR, "server business");
        }

        @ApiLog
        public String credentialEndpoint(String token, String note) {
            return "ok";
        }

        @ApiLog
        public String leakingFailureEndpoint() {
            throw new IllegalStateException("upstream failed Authorization: Bearer bearer-secret-123456"
                    + " password=raw-password-123 jwt=" + JWT);
        }

        @ApiLog
        public Map<String, Object> debugRawEndpoint(String token, String password, String note) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("token", token);
            result.put("password", password);
            result.put("note", note);
            return result;
        }

        @ApiLog
        public Map<String, Object> nonStringDebugRawEndpoint(Integer token) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("token", token);
            return result;
        }

        @ApiLog
        public String topLevelResultEndpoint() {
            return "Authorization: Bearer bearer-secret-123456";
        }

        @ApiLog
        public String causeFailureEndpoint() {
            throw new IllegalStateException("jwt parse failed",
                    new MalformedJwtException("malformed-jwt-cause-secret"));
        }

        @ApiLog
        public String deepCauseFailureEndpoint() {
            throw new IllegalStateException("outer failure",
                    new IllegalArgumentException("middle-cause-secret",
                            new SignatureException("signature-cause-secret")));
        }

        @ApiLog
        public String jwtFailureEndpoint() {
            throw new JwtTokenException("invalid credentials",
                    new MalformedJwtException("bad-jwt-cause-secret"));
        }
    }

    @ApiLog
    public static class ClassLevelLoggedService {
        public String ping() {
            return "pong";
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
        when(sanitizer.sanitizeArguments(Mockito.any(String[].class), Mockito.any(Object[].class)))
                .thenReturn("[args]");
        when(sanitizer.sanitizeText(Mockito.anyString()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(sanitizer.sanitize(any())).thenReturn("\"result\"");
        // 默认把异常原样返回（其余用例只关心日志字段）；
        // 堆栈脱敏用例会单独构造真实 LogSanitizer 覆盖此行为。
        when(sanitizer.sanitizeThrowable(Mockito.any(Throwable.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service = proxy(sanitizer, new FrameworkLogProperties());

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

    private LoggedService proxy(LogSanitizer customSanitizer, FrameworkLogProperties properties) {
        return proxy(customSanitizer, properties, Collections.emptySet());
    }

    private LoggedService proxy(LogSanitizer customSanitizer, FrameworkLogProperties properties,
                                Set<String> debugRawKeys) {
        ApiLogAspect aspect = new ApiLogAspect(customSanitizer, properties, debugRawKeys);
        AspectJProxyFactory factory = new AspectJProxyFactory(new LoggedService());
        factory.setProxyTargetClass(true);
        factory.addAspect(aspect);
        return factory.getProxy();
    }

    @Test
    void debugEndpointSkipsSerializationAndLoggingWhenDebugIsDisabled() {
        aspectLogger.setLevel(Level.INFO);

        assertEquals("debug:x", service.debugEndpoint("x"));

        assertTrue(appender.list.isEmpty());
        verify(sanitizer, never()).sanitizeArguments(Mockito.any(Object[].class));
        verify(sanitizer, never()).sanitizeArguments(
                Mockito.any(String[].class), Mockito.any(Object[].class));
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
        verify(sanitizer).sanitizeArguments(
                Mockito.any(String[].class), Mockito.any(Object[].class));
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
        verify(sanitizer, never()).sanitizeArguments(
                Mockito.any(String[].class), Mockito.any(Object[].class));
        verify(sanitizer, never()).sanitize(any());
    }

    @Test
    void businessExceptionLogsWarnWithoutStackAndIsRethrown() {
        aspectLogger.setLevel(Level.INFO);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.businessFailureEndpoint());

        assertEquals("10404", ex.getCode());
        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals(Level.WARN, event.getLevel());
        String message = event.getFormattedMessage();
        assertTrue(message.contains("api_call outcome=failure"), message);
        assertTrue(message.contains("error=BusinessException: missing"), message);
        assertNull(event.getThrowableProxy(), "业务异常不应记录堆栈");
        verify(sanitizer).sanitizeArguments(
                Mockito.any(String[].class), Mockito.any(Object[].class));
    }

    @Test
    void unexpectedExceptionLogsErrorWithStackAndIsRethrown() {
        aspectLogger.setLevel(Level.INFO);
        // 本用例专测堆栈脱敏，必须使用真实 LogSanitizer；mock 会把异常原样返回，测不到脱敏行为
        LoggedService realService = proxy(new LogSanitizer(new ObjectMapper(), 4096, Collections.emptyList()),
                new FrameworkLogProperties());

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> realService.unexpectedFailureEndpoint());

        assertEquals("unexpected", ex.getMessage());
        assertNotNull(ex.getCause(), "测试前提：异常带 cause");
        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals(Level.ERROR, event.getLevel());
        String message = event.getFormattedMessage();
        assertTrue(message.contains("api_call outcome=error"), message);
        assertTrue(message.contains("error=IllegalStateException: unexpected"), message);
        assertNotNull(event.getThrowableProxy(), "非预期异常应记录堆栈");
        // 堆栈必须来自脱敏副本：异常链上的原始 message 可能携带 token，不得原样落盘
        assertTrue(event.getThrowableProxy().getClassName().contains("SanitizedLogThrowable"),
                "堆栈应使用脱敏后的异常副本: " + event.getThrowableProxy().getClassName());
        String stackText = throwableText(event);
        assertFalse(stackText.contains(JWT),
                "堆栈中 cause 的 JWT 必须被脱敏: " + stackText);
        // 脱敏副本必须保留异常链：Logback 的 IThrowableProxy.getCause() 在部分实现下返回 null，
        // 因此直接从 proxy 取回真实异常对象检查其 cause，避免误判。
        Throwable logged = throwableOf(event);
        assertNotNull(logged, "应能从日志事件取回异常对象");
        assertNotNull(logged.getCause(),
                "脱敏副本必须保留异常链（cause），否则排障信息丢失；实际堆栈: " + throwableText(event));
        assertFalse(throwableText(event).contains(JWT),
                "堆栈中 cause 的 JWT 必须被脱敏: " + throwableText(event));
    }

    @Test
    void serverSideBusinessExceptionLogsErrorWithStack() {
        aspectLogger.setLevel(Level.INFO);
        LoggedService realService = proxy(new LogSanitizer(new ObjectMapper(), 4096, Collections.emptyList()),
                new FrameworkLogProperties());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> realService.serverBusinessFailureEndpoint());

        assertEquals("10500", ex.getCode());
        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals(Level.ERROR, event.getLevel());
        String message = event.getFormattedMessage();
        assertTrue(message.contains("api_call outcome=error"), message);
        assertTrue(message.contains("error=BusinessException: server business"), message);
        assertNotNull(event.getThrowableProxy(), "5xx 业务异常应按非预期异常记录堆栈");
        assertTrue(event.getThrowableProxy().getClassName().contains("SanitizedLogThrowable"),
                "堆栈应使用脱敏后的异常副本");
    }

    @Test
    void globalPropertiesDisableArgumentAndResultLogging() {
        aspectLogger.setLevel(Level.INFO);
        FrameworkLogProperties props = new FrameworkLogProperties();
        props.getApi().setLogArgs(false);
        props.getApi().setLogResult(false);
        LoggedService customService = proxy(sanitizer, props);

        assertEquals("info:y", customService.infoEndpoint("y"));

        assertEquals(1, appender.list.size());
        String message = appender.list.get(0).getFormattedMessage();
        assertTrue(message.contains("args=[disabled]"), message);
        assertTrue(message.contains("result=[disabled]"), message);
        verify(sanitizer, never()).sanitizeArguments(Mockito.any(Object[].class));
        verify(sanitizer, never()).sanitizeArguments(
                Mockito.any(String[].class), Mockito.any(Object[].class));
        verify(sanitizer, never()).sanitize(any());
    }

    @Test
    void loggingFailureDoesNotBreakSuccessfulBusinessCall() {
        aspectLogger.setLevel(Level.INFO);
        LogSanitizer failing = mock(LogSanitizer.class);
        when(failing.sanitizeArguments(Mockito.any(String[].class), Mockito.any(Object[].class)))
                .thenThrow(new IllegalStateException("sanitize args failed"));
        when(failing.sanitize(any())).thenThrow(new IllegalStateException("sanitize result failed"));
        LoggedService customService = proxy(failing, new FrameworkLogProperties());

        assertEquals("info:x", customService.infoEndpoint("x"));
        assertTrue(appender.list.isEmpty(), "日志失败不应额外产生成功日志");
    }

    @Test
    void loggingFailureDoesNotReplaceBusinessException() {
        aspectLogger.setLevel(Level.INFO);
        LogSanitizer failing = mock(LogSanitizer.class);
        when(failing.sanitizeArguments(Mockito.any(String[].class), Mockito.any(Object[].class)))
                .thenThrow(new IllegalStateException("sanitize args failed"));
        LoggedService customService = proxy(failing, new FrameworkLogProperties());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> customService.businessFailureEndpoint());

        assertEquals("10404", ex.getCode());
    }

    @Test
    void classLevelAnnotationUsesInfoLevelByDefault() {
        aspectLogger.setLevel(Level.DEBUG);
        ApiLogAspect aspect = new ApiLogAspect(sanitizer, new FrameworkLogProperties());
        AspectJProxyFactory factory = new AspectJProxyFactory(new ClassLevelLoggedService());
        factory.setProxyTargetClass(true);
        factory.addAspect(aspect);
        ClassLevelLoggedService customService = factory.getProxy();

        assertEquals("pong", customService.ping());

        assertEquals(1, appender.list.size());
        assertEquals(Level.INFO, appender.list.get(0).getLevel());
        assertTrue(appender.list.get(0).getFormattedMessage().contains("ClassLevelLoggedService.ping"));
    }

    @Test
    void passesMethodParameterNamesToSanitizer() {
        aspectLogger.setLevel(Level.INFO);
        ArgumentCaptor<String[]> namesCaptor = ArgumentCaptor.forClass(String[].class);
        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);

        assertEquals("info:y", service.infoEndpoint("y"));

        verify(sanitizer).sanitizeArguments(namesCaptor.capture(), argsCaptor.capture());
        assertArrayEquals(new String[]{"value"}, namesCaptor.getValue());
        assertArrayEquals(new Object[]{"y"}, argsCaptor.getValue());
    }

    @Test
    void namedArgumentsAndFailureMessageMaskCredentialPatternsInLogs() {
        aspectLogger.setLevel(Level.INFO);
        LogSanitizer realSanitizer = new LogSanitizer(new ObjectMapper(), 4096, Collections.emptyList());
        LoggedService realService = proxy(realSanitizer, new FrameworkLogProperties());

        assertEquals("ok", realService.credentialEndpoint(
                "plain-token-123", "Authorization: Bearer bearer-secret-123456"));

        assertEquals(1, appender.list.size());
        String successLog = appender.list.get(0).getFormattedMessage();
        assertTrue(successLog.contains("\"token\":\"***\""), successLog);
        assertFalse(successLog.contains("plain-token-123"), successLog);
        assertFalse(successLog.contains("bearer-secret-123456"), successLog);
        assertFalse(successLog.contains("Bearer"), successLog);

        appender.list.clear();
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> realService.leakingFailureEndpoint());
        assertTrue(ex.getMessage().contains(JWT), "原始异常消息不应被修改");

        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals(Level.ERROR, event.getLevel());
        String errorLog = event.getFormattedMessage();
        assertTrue(errorLog.contains("error=IllegalStateException: upstream failed"), errorLog);
        assertTrue(errorLog.contains("password=***"), errorLog);
        assertFalse(errorLog.contains(JWT), errorLog);
        assertFalse(errorLog.contains("bearer-secret-123456"), errorLog);
        assertFalse(errorLog.contains("raw-password-123"), errorLog);
    }

    @Test
    void errorSummaryAppendsCauseSimpleNameWithoutCauseMessage() {
        aspectLogger.setLevel(Level.INFO);

        assertThrows(IllegalStateException.class, () -> service.causeFailureEndpoint());

        assertEquals(1, appender.list.size());
        String message = appender.list.get(0).getFormattedMessage();
        assertTrue(message.contains("error=IllegalStateException: jwt parse failed (cause=MalformedJwtException)"),
                message);
        assertFalse(message.contains("malformed-jwt-cause-secret"), message);

        appender.list.clear();
        assertThrows(IllegalStateException.class, () -> service.deepCauseFailureEndpoint());
        String deepMessage = appender.list.get(0).getFormattedMessage();
        assertTrue(deepMessage.contains(
                "error=IllegalStateException: outer failure (cause=IllegalArgumentException)"), deepMessage);
        assertFalse(deepMessage.contains("middle-cause-secret"), deepMessage);
        assertFalse(deepMessage.contains("signature-cause-secret"), deepMessage);

        appender.list.clear();
        assertThrows(IllegalStateException.class, () -> service.unexpectedFailureEndpoint());
        String noCauseMessage = appender.list.get(0).getFormattedMessage();
        assertTrue(noCauseMessage.contains("error=IllegalStateException: unexpected"), noCauseMessage);
        // 该端点现在带 cause（用于验证堆栈脱敏），摘要仍只出现 cause 的简单类名
        assertTrue(noCauseMessage.contains("(cause=IllegalArgumentException)"), noCauseMessage);
        assertFalse(noCauseMessage.contains("unexpected-cause-secret"), noCauseMessage);
    }

    @Test
    void jwtFailureWarnSummaryShowsCauseTypeWithoutCauseMessageOrStack() {
        aspectLogger.setLevel(Level.INFO);

        JwtTokenException ex = assertThrows(JwtTokenException.class, () -> service.jwtFailureEndpoint());

        assertEquals("10401", ex.getCode());
        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals(Level.WARN, event.getLevel());
        assertNull(event.getThrowableProxy(), "401 业务异常不应记录堆栈");
        String message = event.getFormattedMessage();
        assertTrue(message.contains("error=JwtTokenException: invalid credentials (cause=MalformedJwtException)"),
                message);
        assertFalse(message.contains("bad-jwt-cause-secret"), message);
    }

    @Test
    void debugRawKeysFromConstructorArePassedToSanitizerForArgsAndResult() {
        aspectLogger.setLevel(Level.INFO);
        LogSanitizer realSanitizer = new LogSanitizer(new ObjectMapper(), 4096, Collections.emptyList());
        LoggedService rawService = proxy(realSanitizer, new FrameworkLogProperties(), Set.of("token", "note"));

        Map<String, Object> result = rawService.debugRawEndpoint(
                "plain-token-123", "P@ssw0rd!", "Authorization: Bearer bearer-secret-123456");

        assertEquals("plain-token-123", result.get("token"));
        assertEquals(1, appender.list.size());
        String message = appender.list.get(0).getFormattedMessage();
        assertTrue(message.contains("\"token\":\"plain-token-123\""), message);
        assertTrue(message.contains("\"password\":\"***\""), message);
        assertTrue(message.contains("\"note\":\"Authorization: Bearer bearer-secret-123456\""), message);
        assertFalse(message.contains("P@ssw0rd!"), message);

        // 非字符串白名单参数（Integer token）仍按字段名脱敏，参数与结果都不输出明文
        appender.list.clear();
        rawService.nonStringDebugRawEndpoint(123456);
        assertEquals(1, appender.list.size());
        String nonStringMessage = appender.list.get(0).getFormattedMessage();
        assertTrue(nonStringMessage.contains("\"token\":\"***\""), nonStringMessage);
        assertFalse(nonStringMessage.contains("123456"), nonStringMessage);
    }

    @Test
    void debugRawKeysDoNotBypassContentMaskingForUnnamedTopLevelResult() {
        aspectLogger.setLevel(Level.INFO);
        LogSanitizer realSanitizer = new LogSanitizer(new ObjectMapper(), 4096, Collections.emptyList());
        LoggedService rawService = proxy(realSanitizer, new FrameworkLogProperties(), Set.of("note", "token"));

        assertEquals("Authorization: Bearer bearer-secret-123456", rawService.topLevelResultEndpoint());

        assertEquals(1, appender.list.size());
        String message = appender.list.get(0).getFormattedMessage();
        assertTrue(message.contains("\"Authorization: ***\""), message);
        assertFalse(message.contains("bearer-secret-123456"), message);
    }

    @Test
    void legacyTwoArgConstructorDoesNotApplyDebugRawKeys() {
        aspectLogger.setLevel(Level.INFO);
        LogSanitizer realSanitizer = new LogSanitizer(new ObjectMapper(), 4096, Collections.emptyList());
        FrameworkLogProperties props = new FrameworkLogProperties();
        props.getApi().setDebugRawKeys(Collections.singletonList("token"));
        LoggedService legacyService = proxy(realSanitizer, props);

        legacyService.debugRawEndpoint("plain-token-123", "P@ssw0rd!", "plain-note");

        assertEquals(1, appender.list.size());
        String message = appender.list.get(0).getFormattedMessage();
        assertTrue(message.contains("\"token\":\"***\""), message);
        assertFalse(message.contains("plain-token-123"), message);
        assertFalse(message.contains("P@ssw0rd!"), message);
    }

    /** 把日志事件的异常链拼成文本，用于断言堆栈里不含明文。 */
    private static String throwableText(ILoggingEvent event) {
        if (event.getThrowableProxy() == null) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        appendThrowableText(text, event.getThrowableProxy());
        return text.toString();
    }

    /** 从日志事件取回真实异常对象（Logback 的 IThrowableProxy 接口本身不提供该能力）。 */
    private static Throwable throwableOf(ILoggingEvent event) {
        ch.qos.logback.classic.spi.IThrowableProxy proxy = event.getThrowableProxy();
        if (proxy instanceof ch.qos.logback.classic.spi.ThrowableProxy throwableProxy) {
            return throwableProxy.getThrowable();
        }
        return null;
    }

    private static void appendThrowableText(StringBuilder text, ch.qos.logback.classic.spi.IThrowableProxy proxy) {
        if (proxy == null) {
            return;
        }
        if (proxy instanceof ch.qos.logback.classic.spi.ThrowableProxy throwableProxy) {
            appendThrowableText(text, throwableProxy.getThrowable(), 0);
            return;
        }
        text.append(proxy.getClassName()).append(": ").append(proxy.getMessage()).append('\n');
        for (ch.qos.logback.classic.spi.StackTraceElementProxy element : proxy.getStackTraceElementProxyArray()) {
            text.append(element).append('\n');
        }
        appendThrowableText(text, proxy.getCause());
    }

    /** 直接遍历真实异常链：Logback 的 proxy.getCause() 在部分实现下返回 null，读真实异常更可靠。 */
    private static void appendThrowableText(StringBuilder text, Throwable throwable, int depth) {
        if (throwable == null || depth > 32) {
            return;
        }
        text.append(throwable.getClass().getName()).append(": ").append(throwable.getMessage()).append('\n');
        for (StackTraceElement element : throwable.getStackTrace()) {
            text.append(element).append('\n');
        }
        appendThrowableText(text, throwable.getCause(), depth + 1);
    }
}
