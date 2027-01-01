package com.hpny.framework.web;

import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * 配置驱动的跨域规则。
 *
 * <p>默认<b>不启用</b>：跨域必须显式开启。启用时必须提供明确的来源，且当
 * {@code allowCredentials=true} 时禁止任何包含通配符 {@code *} 的来源模式（包括 {@code "*"} 与
 * {@code https://*.example.com} 这类子域通配）——否则任意（子域）站点都能携带凭证读取响应。</p>
 */
public class CorsConfig implements WebMvcConfigurer {

    private final FrameworkWebProperties.Cors properties;

    public CorsConfig(FrameworkWebProperties properties) {
        this.properties = properties.getCors();
        validate();
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns(properties.getAllowedOriginPatterns().toArray(new String[0]))
                .allowedMethods(properties.getAllowedMethods().toArray(new String[0]))
                .allowedHeaders(properties.getAllowedHeaders().toArray(new String[0]))
                .allowCredentials(properties.isAllowCredentials())
                .maxAge(properties.getMaxAge());
    }

    private void validate() {
        List<String> origins = properties.getAllowedOriginPatterns();
        if (origins == null || origins.isEmpty()) {
            throw new IllegalStateException("framework.web.cors.enabled=true 时必须配置 allowed-origin-patterns");
        }
        for (String origin : origins) {
            if (origin == null || origin.trim().isEmpty()) {
                throw new IllegalStateException("framework.web.cors.allowed-origin-patterns 不能包含空值");
            }
        }
        if (properties.getAllowedMethods() == null || properties.getAllowedMethods().isEmpty()) {
            throw new IllegalStateException("framework.web.cors.allowed-methods 不能为空");
        }
        if (properties.getAllowedHeaders() == null || properties.getAllowedHeaders().isEmpty()) {
            throw new IllegalStateException("framework.web.cors.allowed-headers 不能为空");
        }
        if (properties.isAllowCredentials()) {
            for (String origin : origins) {
                if (origin != null && origin.contains("*")) {
                    throw new IllegalStateException(
                            "允许携带凭证时不能使用通配符来源模式（包含 *）: " + origin + "，请配置明确的来源");
                }
            }
        }
    }
}
