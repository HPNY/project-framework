package com.hpny.framework.web;

/**
 * 框架内置的通用错误码。响应体统一为 {@code code / message / result}。
 */
public enum CommonErrorCode implements ErrorCode {

    SUCCESS("10000", "操作成功", 200),
    BAD_REQUEST("10400", "请求参数错误", 400),
    UNAUTHORIZED("10401", "未认证或凭证无效", 401),
    FORBIDDEN("10403", "无权访问", 403),
    NOT_FOUND("10404", "资源不存在", 404),
    METHOD_NOT_ALLOWED("10405", "请求方法不支持", 405),
    NOT_ACCEPTABLE("10406", "请求的响应格式不支持", 406),
    CONFLICT("10409", "请求冲突", 409),
    PAYLOAD_TOO_LARGE("10413", "请求内容过大", 413),
    UNSUPPORTED_MEDIA_TYPE("10415", "不支持的媒体类型", 415),
    TOO_MANY_REQUESTS("10429", "操作过于频繁，请稍后重试", 429),
    INTERNAL_ERROR("10500", "系统异常，请联系管理员", 500),
    SERVICE_UNAVAILABLE("10503", "服务暂时不可用，请稍后重试", 503);

    private final String code;
    private final String message;
    private final int httpStatus;

    CommonErrorCode(String code, String message, int httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public int getHttpStatus() {
        return httpStatus;
    }
}
