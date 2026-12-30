package com.hpny.framework.web;

/**
 * 可预期的业务异常。由 {@link GlobalExceptionHandler} 转换为统一响应。
 *
 * <p>与既有项目的区别：正确调用 {@link RuntimeException#RuntimeException(String, Throwable)}，
 * {@code getMessage()} 不再依赖字段遮蔽；同时携带 HTTP 状态码。</p>
 */
public class BusinessException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String code;
    private final int httpStatus;

    public BusinessException(String message) {
        this(CommonErrorCode.BAD_REQUEST, message, null);
    }

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.getMessage(), null);
    }

    public BusinessException(ErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    public BusinessException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.code = errorCode.getCode();
        this.httpStatus = errorCode.getHttpStatus();
    }

    public BusinessException(String code, String message, int httpStatus) {
        this(code, message, httpStatus, null);
    }

    public BusinessException(String code, String message, int httpStatus, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.httpStatus = httpStatus;
    }

    public String getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
