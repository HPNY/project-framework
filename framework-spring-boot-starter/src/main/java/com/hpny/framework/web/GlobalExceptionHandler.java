package com.hpny.framework.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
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

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException ex,
                                                                      HttpServletRequest request) {
        int status = normalizeStatus(ex.getHttpStatus());
        if (status >= 500) {
            log.error("业务处理失败 method={} path={} code={} message={}",
                    method(request), path(request), ex.getCode(), ex.getMessage(), ex);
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

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(ConstraintViolationException ex,
                                                                        HttpServletRequest request) {
        String message = ex.getConstraintViolations() == null ? null
                : ex.getConstraintViolations().stream()
                .map(this::formatConstraintViolation)
                .collect(Collectors.joining("; "));
        return badRequest(message, request, ex);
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
        log.error("未处理异常 method={} path={}", method(request), path(request), ex);
        return ResponseEntity.status(CommonErrorCode.INTERNAL_ERROR.getHttpStatus())
                .body(ApiResponse.<Void>failure(CommonErrorCode.INTERNAL_ERROR, INTERNAL_ERROR_MESSAGE));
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
        List<FieldError> fieldErrors = bindingResult.getFieldErrors();
        if (!fieldErrors.isEmpty()) {
            return fieldErrors.stream()
                    .map(error -> error.getField() + ": " + safeMessage(error))
                    .collect(Collectors.joining("; "));
        }
        return bindingResult.getAllErrors().stream()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .filter(message -> message != null && !message.trim().isEmpty())
                .collect(Collectors.joining("; "));
    }

    private String formatConstraintViolation(ConstraintViolation<?> violation) {
        String path = violation.getPropertyPath() == null ? "" : violation.getPropertyPath().toString();
        return (path.isEmpty() ? "" : path + ": ") + violation.getMessage();
    }

    private String safeMessage(FieldError error) {
        return error.getDefaultMessage() == null ? "参数不合法" : error.getDefaultMessage();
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
