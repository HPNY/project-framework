package com.hpny.framework.autoconfigure;

import com.hpny.framework.logging.FrameworkLogProperties;
import com.hpny.framework.logging.TraceIdFilter;
import com.hpny.framework.web.CorsConfig;
import com.hpny.framework.web.FrameworkWebProperties;
import com.hpny.framework.web.GlobalExceptionHandler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/**
 * Web 相关自动装配：统一异常处理、CORS 与 TraceId 过滤器。仅 Servlet Web 应用且 classpath 中存在
 * Spring MVC / Servlet API 时生效（{@code spring-boot-starter-web} 已改为可选依赖）。
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = {
        "org.springframework.web.servlet.DispatcherServlet",
        "jakarta.servlet.Filter",
        "org.springframework.web.servlet.config.annotation.WebMvcConfigurer"
})
@EnableConfigurationProperties({FrameworkWebProperties.class, FrameworkLogProperties.class})
public class FrameworkWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnProperty(prefix = "framework.web.cors", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean
    public CorsConfig corsConfig(FrameworkWebProperties properties) {
        return new CorsConfig(properties);
    }

    @Bean
    @ConditionalOnProperty(prefix = "framework.logging.trace-id", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "traceIdFilter")
    public FilterRegistrationBean<TraceIdFilter> traceIdFilter(FrameworkLogProperties properties) {
        FilterRegistrationBean<TraceIdFilter> registration =
                new FilterRegistrationBean<>(new TraceIdFilter(properties.getTraceId()));
        registration.setName("traceIdFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.addUrlPatterns("/*");
        return registration;
    }
}
