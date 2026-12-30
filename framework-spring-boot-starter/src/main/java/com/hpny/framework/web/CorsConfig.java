package com.hpny.framework.web;

import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * 配置驱动的跨域规则。
 *
 * <p>原项目无条件放开 {@code allowedOriginPatterns("*")} 且允许携带凭证，存在跨站读取风险。
 * 新实现默认不启用；启用时必须提供明确的来源。若同时开启携带凭证，禁止直接使用 {@code "*"}。</p>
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
        if (properties.getAllowedMethods() == null || properties.getAllowedMethods().isEmpty()) {
            throw new IllegalStateException("framework.web.cors.allowed-methods 不能为空");
        }
        if (properties.getAllowedHeaders() == null || properties.getAllowedHeaders().isEmpty()) {
            throw new IllegalStateException("framework.web.cors.allowed-headers 不能为空");
        }
        if (properties.isAllowCredentials() && origins.contains("*")) {
            throw new IllegalStateException("允许携带凭证时不能使用通配符来源 \"*\"，请配置明确的来源");
        }
    }
}
