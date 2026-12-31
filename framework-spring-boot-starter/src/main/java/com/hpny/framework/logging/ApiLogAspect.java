package com.hpny.framework.logging;

import com.hpny.framework.web.BusinessException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;

/**
 * {@link ApiLog} 访问日志切面。
 *
 * <p>只对显式标注 {@link ApiLog} 的方法或类生效，并按字段名脱敏；不把文件、流、
 * 字节数组内容或完整令牌写入日志。业务异常记 WARN 且不带堆栈，非预期异常记 ERROR
 * 并带堆栈后原样抛出。</p>
 */
@Aspect
public class ApiLogAspect {

    private static final Logger log = LoggerFactory.getLogger(ApiLogAspect.class);
    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;
    private static final int MAX_URI_LENGTH = 256;

    private final LogSanitizer sanitizer;
    private final FrameworkLogProperties properties;

    public ApiLogAspect(LogSanitizer sanitizer, FrameworkLogProperties properties) {
        this.sanitizer = sanitizer;
        this.properties = properties;
    }

    @Around("@annotation(com.hpny.framework.logging.ApiLog) || @within(com.hpny.framework.logging.ApiLog)")
    public Object logApiCall(ProceedingJoinPoint joinPoint) throws Throwable {
        ApiLog apiLog = findApiLog(joinPoint);
        String target = targetName(joinPoint);
        HttpServletRequest request = currentRequest();
        String httpMethod = request == null ? "-" : LogSanitizer.safeHeader(request.getMethod());
        String uri = request == null ? "-" : truncate(LogSanitizer.safeHeader(request.getRequestURI()), MAX_URI_LENGTH);

        boolean logArgs = properties.getApi().isLogArgs() && (apiLog == null || apiLog.args());
        boolean logResult = properties.getApi().isLogResult() && (apiLog == null || apiLog.result());
        long startNanos = System.nanoTime();
        try {
            Object result = joinPoint.proceed();
            ApiLog.Level level = apiLog == null ? ApiLog.Level.INFO : apiLog.level();
            if (isEnabled(level)) {
                String args = logArgs ? sanitizer.sanitizeArguments(joinPoint.getArgs()) : "[disabled]";
                String resultText = logResult ? sanitizer.sanitize(result) : "[disabled]";
                logSuccess(level, target, httpMethod, uri, elapsedMillis(startNanos), args, resultText);
            }
            return result;
        } catch (Throwable ex) {
            long elapsedMillis = elapsedMillis(startNanos);
            boolean expected = ex instanceof BusinessException
                    && ((BusinessException) ex).getHttpStatus() < 500;
            String args = logArgs ? sanitizer.sanitizeArguments(joinPoint.getArgs()) : "[disabled]";
            String error = errorSummary(ex);
            if (expected) {
                log.warn("api_call outcome=failure target={} httpMethod={} uri={} elapsedMs={} args={} error={}",
                        target, httpMethod, uri, elapsedMillis, args, error);
            } else {
                log.error("api_call outcome=error target={} httpMethod={} uri={} elapsedMs={} args={} error={}",
                        target, httpMethod, uri, elapsedMillis, args, error, ex);
            }
            throw ex;
        }
    }

    private ApiLog findApiLog(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        ApiLog annotation = AnnotatedElementUtils.findMergedAnnotation(method, ApiLog.class);
        if (annotation == null && joinPoint.getTarget() != null) {
            Class<?> targetClass = AopUtils.getTargetClass(joinPoint.getTarget());
            annotation = AnnotatedElementUtils.findMergedAnnotation(targetClass, ApiLog.class);
        }
        return annotation;
    }

    private String targetName(ProceedingJoinPoint joinPoint) {
        return joinPoint.getSignature().getDeclaringType().getSimpleName()
                + "." + joinPoint.getSignature().getName();
    }

    private HttpServletRequest currentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes) {
            return ((ServletRequestAttributes) attributes).getRequest();
        }
        return null;
    }

    private long elapsedMillis(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }

    private String errorSummary(Throwable ex) {
        String message = ex.getMessage();
        if (message == null) {
            message = "";
        }
        message = LogSanitizer.safeHeader(message);
        return ex.getClass().getSimpleName() + ": " + truncate(message, MAX_ERROR_MESSAGE_LENGTH);
    }

    private String truncate(String text, int maxLength) {
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "...";
    }

    private boolean isEnabled(ApiLog.Level level) {
        switch (level) {
            case TRACE:
                return log.isTraceEnabled();
            case DEBUG:
                return log.isDebugEnabled();
            case WARN:
                return log.isWarnEnabled();
            case INFO:
            default:
                return log.isInfoEnabled();
        }
    }

    private void logSuccess(ApiLog.Level level, String target, String httpMethod, String uri,
                            long elapsedMillis, String args, String resultText) {
        switch (level) {
            case TRACE:
                log.trace("api_call outcome=success target={} httpMethod={} uri={} elapsedMs={} args={} result={}",
                        target, httpMethod, uri, elapsedMillis, args, resultText);
                break;
            case DEBUG:
                log.debug("api_call outcome=success target={} httpMethod={} uri={} elapsedMs={} args={} result={}",
                        target, httpMethod, uri, elapsedMillis, args, resultText);
                break;
            case WARN:
                log.warn("api_call outcome=success target={} httpMethod={} uri={} elapsedMs={} args={} result={}",
                        target, httpMethod, uri, elapsedMillis, args, resultText);
                break;
            case INFO:
            default:
                log.info("api_call outcome=success target={} httpMethod={} uri={} elapsedMs={} args={} result={}",
                        target, httpMethod, uri, elapsedMillis, args, resultText);
                break;
        }
    }
}
