package com.hpny.framework.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.logging.LogSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.MethodValidationException;
import org.springframework.validation.method.MethodValidationResult;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingMatrixVariableException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.MissingRequestCookieException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 全局异常处理：把业务异常、参数校验异常和未知异常统一转换为 {@link ApiResponse}。
 *
 * <p>不调用 {@code printStackTrace()}，也不把所有异常都当成 HTTP 200：按异常类型返回
 * 真实状态码。未知异常只向客户端返回通用信息，堆栈仅写入服务端日志。</p>
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String INVALID_BODY_MESSAGE = "请求体缺失或格式错误";
    private static final String INTERNAL_ERROR_MESSAGE = CommonErrorCode.INTERNAL_ERROR.getMessage();

    /**
     * 异常日志脱敏器。刻意不依赖容器注入：{@code GlobalExceptionHandler} 必须能在没有
     * LogSanitizer Bean 的独立 MockMvc 测试中直接实例化，因此自带一个仅做文本脱敏的实例。
     */
    private final LogSanitizer logSanitizer = new LogSanitizer(new ObjectMapper(), 2048, null);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException ex,
                                                                      HttpServletRequest request) {
        int status = normalizeStatus(ex.getHttpStatus());
        if (status >= 500) {
            log.error("业务处理失败 method={} path={} code={} message={}",
                    method(request), path(request), ex.getCode(), safeMessage(ex.getMessage()),
                    logSanitizer.sanitizeThrowable(ex));
        } else {
            log.warn("业务请求失败 method={} path={} code={} message={}",
                    method(request), path(request), ex.getCode(), ex.getMessage());
        }
        return ResponseEntity.status(status)
                .body(ApiResponse.<Void>failure(ex.getCode(), ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                           HttpServletRequest request) {
        return badRequest(formatBindingErrors(ex.getBindingResult()), request, ex);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiResponse<Void>> handleBindException(BindException ex, HttpServletRequest request) {
        return badRequest(formatBindingErrors(ex.getBindingResult()), request, ex);
    }

    /**
     * Spring 6.1+ 对 Controller 方法参数约束（如 {@code @RequestParam @Min(1)}）的内置校验结果。
     * 它继承自 {@link ResponseStatusException}（400），若不显式处理会被 {@code Exception} 兜底成 500。
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Void>> handleHandlerMethodValidation(HandlerMethodValidationException ex,
                                                                            HttpServletRequest request) {
        return badRequest(formatMethodValidation(ex), request, ex);
    }

    /**
     * AOP 方法校验（{@code @Validated} + 方法参数约束）抛出的聚合校验异常，同样应是 400。
     */
    @ExceptionHandler(MethodValidationException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodValidation(MethodValidationException ex,
                                                                     HttpServletRequest request) {
        return badRequest(formatMethodValidation(ex), request, ex);
    }

    /**
     * 缺少必填请求头、Cookie、路径/矩阵变量等请求绑定失败：语义是 400，而不是 500。
     */
    @ExceptionHandler(ServletRequestBindingException.class)
    public ResponseEntity<ApiResponse<Void>> handleRequestBinding(ServletRequestBindingException ex,
                                                                  HttpServletRequest request) {
        String message;
        if (ex instanceof MissingRequestHeaderException) {
            message = "缺少必填请求头: " + ((MissingRequestHeaderException) ex).getHeaderName();
        } else if (ex instanceof MissingRequestCookieException) {
            message = "缺少必填 Cookie: " + ((MissingRequestCookieException) ex).getCookieName();
        } else if (ex instanceof MissingPathVariableException) {
            message = "缺少必填路径参数: " + ((MissingPathVariableException) ex).getVariableName();
        } else if (ex instanceof MissingMatrixVariableException) {
            message = "缺少必填矩阵变量: " + ((MissingMatrixVariableException) ex).getVariableName();
        } else {
            message = "请求参数缺失或格式错误";
        }
        return badRequest(message, request, ex);
    }

    /**
     * 保留 {@link ResponseStatusException} 声明的 HTTP 状态与原因；否则会被 {@code Exception} 兜底成 500。
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> handleResponseStatus(ResponseStatusException ex,
                                                                  HttpServletRequest request) {
        int status = normalizeStatus(ex.getStatusCode().value());
        CommonErrorCode known = commonErrorCode(status);
        String code = known == null ? "10" + status : known.getCode();
        String detail = StringUtils.hasText(ex.getReason()) ? ex.getReason()
                : known == null ? "请求处理失败" : known.getMessage();
        if (status >= 500) {
            log.error("请求处理失败 method={} path={} status={} message={}",
                    method(request), path(request), status, detail, ex);
        } else {
            log.debug("请求被拒绝 method={} path={} status={} message={}",
                    method(request), path(request), status, detail);
        }
        return ResponseEntity.status(status).body(ApiResponse.<Void>failure(code, detail));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotReadable(HttpMessageNotReadableException ex,
                                                               HttpServletRequest request) {
        return badRequest(INVALID_BODY_MESSAGE, request, ex);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingParameter(MissingServletRequestParameterException ex,
                                                                    HttpServletRequest request) {
        return badRequest("缺少必填参数: " + ex.getParameterName(), request, ex);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingPart(MissingServletRequestPartException ex,
                                                               HttpServletRequest request) {
        return badRequest("缺少必填上传内容: " + ex.getRequestPartName(), request, ex);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                                HttpServletRequest request) {
        return badRequest("参数类型错误: " + ex.getName(), request, ex);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex,
                                                                      HttpServletRequest request) {
        CommonErrorCode code = CommonErrorCode.METHOD_NOT_ALLOWED;
        log.debug("请求方法不支持 method={} path={} message={}", method(request), path(request), ex.getMessage());
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(code.getHttpStatus());
        if (ex.getSupportedHttpMethods() != null) {
            builder.allow(ex.getSupportedHttpMethods().toArray(new HttpMethod[0]));
        }
        return builder.body(ApiResponse.<Void>failure(code));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex,
                                                                         HttpServletRequest request) {
        CommonErrorCode code = CommonErrorCode.UNSUPPORTED_MEDIA_TYPE;
        log.debug("不支持的媒体类型 method={} path={} message={}", method(request), path(request), ex.getMessage());
        return ResponseEntity.status(code.getHttpStatus()).body(ApiResponse.<Void>failure(code));
    }

    /**
     * 内容协商失败：客户端 {@code Accept} 头要求的响应格式服务端无法提供。
     * 不显式处理会被 {@code Exception} 兜底成 500，把"格式不支持"报成"服务崩溃"。
     */
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotAcceptable(HttpMediaTypeNotAcceptableException ex,
                                                                 HttpServletRequest request) {
        CommonErrorCode code = CommonErrorCode.NOT_ACCEPTABLE;
        log.debug("响应格式不支持 method={} path={} message={}", method(request), path(request), ex.getMessage());
        return ResponseEntity.status(code.getHttpStatus()).body(ApiResponse.<Void>failure(code));
    }

    /**
     * 上传内容超过服务端上限（{@code spring.servlet.multipart.max-file-size} 等）。
     * 不显式处理同样会被兜底成 500，真实原因"文件太大"会丢失。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handlePayloadTooLarge(MaxUploadSizeExceededException ex,
                                                                  HttpServletRequest request) {
        CommonErrorCode code = CommonErrorCode.PAYLOAD_TOO_LARGE;
        log.warn("请求内容过大 method={} path={} message={}", method(request), path(request), ex.getMessage());
        return ResponseEntity.status(code.getHttpStatus()).body(ApiResponse.<Void>failure(code));
    }

    /**
     * 异步请求超时（{@code spring.mvc.async.request-timeout}）。语义是 503 而非 500：
     * 客户端可以安全重试，而 500 会让它以为服务端崩了。
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public ResponseEntity<ApiResponse<Void>> handleAsyncTimeout(AsyncRequestTimeoutException ex,
                                                               HttpServletRequest request) {
        CommonErrorCode code = CommonErrorCode.SERVICE_UNAVAILABLE;
        log.warn("异步请求超时 method={} path={}", method(request), path(request));
        return ResponseEntity.status(code.getHttpStatus()).body(ApiResponse.<Void>failure(code));
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoHandlerFoundException ex, HttpServletRequest request) {
        CommonErrorCode code = CommonErrorCode.NOT_FOUND;
        log.debug("接口不存在 method={} path={}", method(request), path(request));
        return ResponseEntity.status(code.getHttpStatus()).body(ApiResponse.<Void>failure(code));
    }

    /**
     * Spring Boot 3.2+ 在静态资源映射开启而资源不存在时抛此异常。
     * 不显式处理的话会被 {@code Exception} 兜底成 500，把"资源不存在"报成"服务崩溃"。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResourceFound(NoResourceFoundException ex,
                                                                  HttpServletRequest request) {
        CommonErrorCode code = CommonErrorCode.NOT_FOUND;
        log.debug("资源不存在 method={} path={} message={}", method(request), path(request), ex.getMessage());
        return ResponseEntity.status(code.getHttpStatus()).body(ApiResponse.<Void>failure(code));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnhandled(Exception ex, HttpServletRequest request) {
        // 原始异常的 message/cause 可能携带 token 或 SQL 参数，交给 logger 前必须脱敏。
        // 显式使用 (String, Throwable) 重载，确保 Logback 渲染的是脱敏副本的堆栈。
        log.error("未处理异常 method=" + method(request)
                        + " path=" + path(request)
                        + " type=" + ex.getClass().getName(),
                logSanitizer.sanitizeThrowable(ex));
        return ResponseEntity.status(CommonErrorCode.INTERNAL_ERROR.getHttpStatus())
                .body(ApiResponse.<Void>failure(CommonErrorCode.INTERNAL_ERROR, INTERNAL_ERROR_MESSAGE));
    }

    /** 日志消息清洗：去除换行并做高置信度凭据模式脱敏，避免日志注入与明文凭据。 */
    private String safeMessage(String message) {
        return LogSanitizer.safeHeader(logSanitizer.sanitizeText(message));
    }

    private ResponseEntity<ApiResponse<Void>> badRequest(String message, HttpServletRequest request, Exception ex) {
        CommonErrorCode code = CommonErrorCode.BAD_REQUEST;
        String detail = message == null || message.trim().isEmpty() ? code.getMessage() : message;
        log.debug("请求参数校验失败 method={} path={} message={}", method(request), path(request), detail);
        return ResponseEntity.status(code.getHttpStatus())
                .body(ApiResponse.<Void>failure(code, detail));
    }

    private String formatBindingErrors(BindingResult bindingResult) {
        if (bindingResult == null) {
            return null;
        }
        List<String> messages = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        List<FieldError> fieldErrors = bindingResult.getFieldErrors();
        for (FieldError error : fieldErrors) {
            String message = error.getField() + ": " + safeMessage(error);
            if (seen.add(message)) {
                messages.add(message);
            }
        }
        // 字段错误与类级错误（@ScriptAssert、类级自定义约束）可能同时存在：
        // 之前一旦有字段错误就直接返回，会吞掉类级信息，客户端只能看到部分问题。
        bindingResult.getGlobalErrors().stream()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .filter(message -> message != null && !message.trim().isEmpty())
                .forEach(message -> {
                    if (seen.add(message)) {
                        messages.add(message);
                    }
                });
        if (messages.isEmpty()) {
            return bindingResult.getAllErrors().stream()
                    .map(DefaultMessageSourceResolvable::getDefaultMessage)
                    .filter(message -> message != null && !message.trim().isEmpty())
                    .collect(Collectors.joining("; "));
        }
        return String.join("; ", messages);
    }

    private String safeMessage(FieldError error) {
        if (error.isBindingFailure()) {
            // 类型转换失败的默认消息包含 Spring 内部类型与原始输入，不能直接回显给客户端
            return "参数不合法";
        }
        return error.getDefaultMessage() == null ? "参数不合法" : error.getDefaultMessage();
    }

    private String formatMethodValidation(MethodValidationResult result) {
        List<String> messages = new ArrayList<>();
        for (ParameterValidationResult parameterResult : result.getParameterValidationResults()) {
            String parameterName = parameterResult.getMethodParameter().getParameterName();
            for (MessageSourceResolvable error : parameterResult.getResolvableErrors()) {
                String field = error instanceof FieldError ? ((FieldError) error).getField() : null;
                String path;
                if (StringUtils.hasText(field)) {
                    path = StringUtils.hasText(parameterName) ? parameterName + "." + field : field;
                } else {
                    path = parameterName;
                }
                messages.add(formatMessage(path, error.getDefaultMessage()));
            }
        }
        for (MessageSourceResolvable error : result.getCrossParameterValidationResults()) {
            messages.add(formatMessage(null, error.getDefaultMessage()));
        }
        return String.join("; ", messages);
    }

    private String formatMessage(String path, String message) {
        String detail = StringUtils.hasText(message) ? message : "参数不合法";
        return StringUtils.hasText(path) ? path + ": " + detail : detail;
    }

    private CommonErrorCode commonErrorCode(int httpStatus) {
        for (CommonErrorCode code : CommonErrorCode.values()) {
            if (code.getHttpStatus() == httpStatus) {
                return code;
            }
        }
        return null;
    }

    private int normalizeStatus(int status) {
        return status >= 400 && status <= 599 ? status : 500;
    }

    private String method(HttpServletRequest request) {
        return request == null ? "-" : request.getMethod();
    }

    private String path(HttpServletRequest request) {
        return request == null ? "-" : request.getRequestURI();
    }
}
