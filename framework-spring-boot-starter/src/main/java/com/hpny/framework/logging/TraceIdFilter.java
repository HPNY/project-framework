package com.hpny.framework.logging;

import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 为每次 HTTP 请求生成或透传安全的请求 ID，写入 MDC 和响应头。
 *
 * <p>调用方传入的请求 ID 必须为 8–64 位字母、数字或 {@code . _ -}，否则重新生成，
 * 防止日志注入。请求结束后恢复 MDC 原值，避免线程复用导致串号。</p>
 */
public class TraceIdFilter extends OncePerRequestFilter {

    private static final Pattern VALID_TRACE_ID = Pattern.compile("[A-Za-z0-9._-]{8,64}");

    private final String headerName;
    private final String mdcKey;

    public TraceIdFilter(FrameworkLogProperties.TraceId properties) {
        if (properties == null) {
            throw new IllegalArgumentException("TraceId 配置不能为 null");
        }
        this.headerName = requireText(properties.getHeaderName(), "headerName");
        this.mdcKey = requireText(properties.getMdcKey(), "mdcKey");
    }

    public String getHeaderName() {
        return headerName;
    }

    public String getMdcKey() {
        return mdcKey;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String incoming = request.getHeader(headerName);
        String traceId = isValidTraceId(incoming) ? incoming : newTraceId();
        String previous = MDC.get(mdcKey);
        MDC.put(mdcKey, traceId);
        response.setHeader(headerName, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            if (previous == null) {
                MDC.remove(mdcKey);
            } else {
                MDC.put(mdcKey, previous);
            }
        }
    }

    static boolean isValidTraceId(String value) {
        return value != null && VALID_TRACE_ID.matcher(value).matches();
    }

    private String newTraceId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static String requireText(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        return value.trim();
    }
}
