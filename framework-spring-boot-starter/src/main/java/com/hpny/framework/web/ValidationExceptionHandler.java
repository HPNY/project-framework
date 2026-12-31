package com.hpny.framework.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

/**
 * 处理 {@link ConstraintViolationException}（方法参数级校验失败），单独成类以便在缺少
 * Jakarta Validation 时不必加载全局异常处理器中的校验相关类型。
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class ValidationExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ValidationExceptionHandler.class);

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(ConstraintViolationException ex,
                                                                        HttpServletRequest request) {
        String message = ex.getConstraintViolations() == null ? null
                : ex.getConstraintViolations().stream()
                .map(this::formatConstraintViolation)
                .collect(Collectors.joining("; "));
        CommonErrorCode code = CommonErrorCode.BAD_REQUEST;
        String detail = message == null || message.trim().isEmpty() ? code.getMessage() : message;
        log.debug("请求参数校验失败 method={} path={} message={}",
                request == null ? "-" : request.getMethod(),
                request == null ? "-" : request.getRequestURI(), detail);
        return ResponseEntity.status(code.getHttpStatus())
                .body(ApiResponse.<Void>failure(code, detail));
    }

    private String formatConstraintViolation(ConstraintViolation<?> violation) {
        String path = violation.getPropertyPath() == null ? "" : violation.getPropertyPath().toString();
        return (path.isEmpty() ? "" : path + ": ") + violation.getMessage();
    }
}
