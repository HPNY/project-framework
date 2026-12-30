package com.hpny.framework.security;

import com.hpny.framework.web.BusinessException;
import com.hpny.framework.web.CommonErrorCode;

/**
 * 登录凭证无效或过期时抛出的统一异常，映射为 HTTP 401。
 */
public class JwtTokenException extends BusinessException {

    private static final long serialVersionUID = 1L;

    public JwtTokenException(String message) {
        super(CommonErrorCode.UNAUTHORIZED, message);
    }

    public JwtTokenException(String message, Throwable cause) {
        super(CommonErrorCode.UNAUTHORIZED, message, cause);
    }
}
