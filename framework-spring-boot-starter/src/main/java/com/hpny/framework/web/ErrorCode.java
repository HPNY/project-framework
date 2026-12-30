package com.hpny.framework.web;

/**
 * 业务错误码契约。业务模块可定义自己的枚举实现该接口，而不必修改框架代码。
 */
public interface ErrorCode {

    String getCode();

    String getMessage();

    int getHttpStatus();
}
