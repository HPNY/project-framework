package com.hpny.framework.logging;

import com.hpny.framework.web.BusinessException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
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
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * {@link ApiLog} 访问日志切面。
 *
 * <p>只对显式标注 {@link ApiLog} 的方法或类生效，并按字段名脱敏；不把文件、流、
 * 字节数组内容或完整令牌写入日志。仅在 dev/local profile 下，由 {@link DebugRawKeysPolicy}
 * 解析的 {@code framework.logging.api.debug-raw-keys} 白名单中名称精确匹配且值为
 * String/CharSequence/Character 的字段才输出明文；异常摘要只追加 cause 的简单类名，
 * 不输出 cause message。HTTP 状态码小于 500 的 {@link BusinessException}
 * 记 WARN 且不带堆栈；5xx 业务异常与非预期异常记 ERROR 并带堆栈；异常均原样抛出。
 * 日志/脱敏本身失败只记 DEBUG，不影响业务结果，也不会覆盖原始异常。</p>
 */
@Aspect
public class ApiLogAspect {

    private static final Logger log = LoggerFactory.getLogger(ApiLogAspect.class);
    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;
    private static final int MAX_URI_LENGTH = 256;

    private final LogSanitizer sanitizer;
    private final FrameworkLogProperties properties;
    private final Set<String> debugRawKeys;

    public ApiLogAspect(LogSanitizer sanitizer, FrameworkLogProperties properties) {
        this(sanitizer, properties, Collections.emptySet());
    }

    /**
     * @param debugRawKeys 已由 {@link DebugRawKeysPolicy} 按 profile 解析后的受控明文白名单；
     *                     仅名称精确匹配且值为 String/CharSequence/Character 的字段输出明文
     */
    public ApiLogAspect(LogSanitizer sanitizer, FrameworkLogProperties properties,
                        Set<String> debugRawKeys) {
        this.sanitizer = sanitizer;
        this.properties = properties;
        Set<String> normalized = new LinkedHashSet<>();
        if (debugRawKeys != null) {
            for (String key : debugRawKeys) {
                if (key == null) {
                    continue;
                }
                String trimmed = key.trim();
                if (!trimmed.isEmpty()) {
                    normalized.add(trimmed);
                }
            }
        }
        this.debugRawKeys = normalized.isEmpty()
                ? Collections.emptySet()
                : Collections.unmodifiableSet(normalized);
    }

    Set<String> getDebugRawKeys() {
        return debugRawKeys;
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
        Object result;
        try {
            result = joinPoint.proceed();
        } catch (Throwable ex) {
            long elapsedMillis = elapsedMillis(startNanos);
            try {
                boolean expected = ex instanceof BusinessException
                        && ((BusinessException) ex).getHttpStatus() < 500;
                String args = sanitizeArguments(joinPoint, logArgs);
                String error = errorSummary(ex);
                if (expected) {
                    log.warn("api_call outcome=failure target={} httpMethod={} uri={} elapsedMs={} args={} error={}",
                            target, httpMethod, uri, elapsedMillis, args, error);
                } else {
                    // 不能把原始异常交给 logger：堆栈里的 cause message 可能携带 token，必须用脱敏副本。
                    // 显式调用 (String, Throwable) 重载：Logback 只有在“最后一个参数是 Throwable 且
                    // 格式串占位符已用完”时才渲染堆栈，这里显式传可确保堆栈一定出现。
                    log.error("api_call outcome=error target=" + target
                                    + " httpMethod=" + httpMethod
                                    + " uri=" + uri
                                    + " elapsedMs=" + elapsedMillis
                                    + " args=" + args
                                    + " error=" + error,
                            sanitizer.sanitizeThrowable(ex));
                }
            } catch (Throwable logError) {
                // 记录日志失败不能覆盖原始业务异常
                log.debug("记录 API 访问失败日志失败: {}", logError.toString());
            }
            throw ex;
        }
        try {
            ApiLog.Level level = apiLog == null ? ApiLog.Level.INFO : apiLog.level();
            if (isEnabled(level)) {
                String args = sanitizeArguments(joinPoint, logArgs);
                String resultText = logResult ? sanitizeResult(result) : "[disabled]";
                logSuccess(level, target, httpMethod, uri, elapsedMillis(startNanos), args, resultText);
            }
        } catch (Throwable logError) {
            // 业务已成功，日志/脱敏失败不影响调用结果
            log.debug("记录 API 访问成功日志失败: {}", logError.toString());
        }
        return result;
    }

    private ApiLog findApiLog(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = resolveTargetMethod(joinPoint, signature);
        ApiLog annotation = AnnotatedElementUtils.findMergedAnnotation(method, ApiLog.class);
        if (annotation == null && joinPoint.getTarget() != null) {
            Class<?> targetClass = AopUtils.getTargetClass(joinPoint.getTarget());
            annotation = AnnotatedElementUtils.findMergedAnnotation(targetClass, ApiLog.class);
        }
        return annotation;
    }

    /**
     * 解析最具体方法：JDK 动态代理（{@code proxy-target-class=false}）下 {@code signature.getMethod()}
     * 返回接口方法，直接读它会拿不到实现类方法上的 {@link ApiLog} 与形参名，导致
     * {@code args=false}/{@code result=false} 被忽略（敏感参数照常入日志）。
     */
    private static Method resolveTargetMethod(ProceedingJoinPoint joinPoint, MethodSignature signature) {
        Method method = signature.getMethod();
        Object target = joinPoint.getTarget();
        if (target == null) {
            return method;
        }
        try {
            return AopUtils.getMostSpecificMethod(method, AopUtils.getTargetClass(target));
        } catch (RuntimeException ex) {
            return method;
        }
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

    private String sanitizeArguments(ProceedingJoinPoint joinPoint, boolean logArgs) {
        if (!logArgs) {
            return "[disabled]";
        }
        String[] names = parameterNames(joinPoint);
        if (debugRawKeys.isEmpty()) {
            return sanitizer.sanitizeArguments(names, joinPoint.getArgs());
        }
        return sanitizer.sanitizeArguments(names, joinPoint.getArgs(), debugRawKeys);
    }

    private String sanitizeResult(Object result) {
        if (debugRawKeys.isEmpty()) {
            return sanitizer.sanitize(result);
        }
        return sanitizer.sanitize(result, debugRawKeys);
    }

    /**
     * 从方法签名读取形参名，供日志按字段名脱敏；拿不到时返回 null 由 LogSanitizer 退回数组形式。
     */
    private String[] parameterNames(ProceedingJoinPoint joinPoint) {
        Signature signature = joinPoint.getSignature();
        if (!(signature instanceof MethodSignature)) {
            return null;
        }
        try {
            MethodSignature methodSignature = (MethodSignature) signature;
            String[] names = methodSignature.getParameterNames();
            if (names == null) {
                // JDK 动态代理下签名方法是接口方法，回退到最具体实现类方法读取形参名
                Method targetMethod = resolveTargetMethod(joinPoint, methodSignature);
                if (targetMethod != null) {
                    java.lang.reflect.Parameter[] parameters = targetMethod.getParameters();
                    names = new String[parameters.length];
                    for (int i = 0; i < parameters.length; i++) {
                        names[i] = parameters[i].getName();
                    }
                }
            }
            return names;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private String errorSummary(Throwable ex) {
        String message = ex.getMessage();
        if (message == null) {
            message = "";
        }
        message = LogSanitizer.safeHeader(sanitizer.sanitizeText(message));
        String summary = ex.getClass().getSimpleName() + ": "
                + truncate(message, MAX_ERROR_MESSAGE_LENGTH);
        Throwable cause = ex.getCause();
        if (cause != null) {
            // 只追加 cause 的简单类名，便于定位 JWT 等失败原因，绝不输出 cause message
            summary = summary + " (cause=" + safeCauseName(cause) + ")";
        }
        return summary;
    }

    private static String safeCauseName(Throwable cause) {
        String simpleName = cause.getClass().getSimpleName();
        if (simpleName == null || simpleName.isEmpty()) {
            return cause.getClass().getName();
        }
        return simpleName;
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
