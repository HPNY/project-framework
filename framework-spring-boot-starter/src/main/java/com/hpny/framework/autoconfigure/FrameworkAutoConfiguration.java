package com.hpny.framework.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.logging.ApiLogAspect;
import com.hpny.framework.logging.FrameworkLogProperties;
import com.hpny.framework.logging.LogSanitizer;
import com.hpny.framework.logging.TraceIdFilter;
import com.hpny.framework.lock.RequestLockAspect;
import com.hpny.framework.redis.RedisUtils;
import com.hpny.framework.security.JwtProperties;
import com.hpny.framework.security.JwtService;
import com.hpny.framework.web.CorsConfig;
import com.hpny.framework.web.FrameworkWebProperties;
import com.hpny.framework.web.GlobalExceptionHandler;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 框架自动装配入口，通过
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports} 注册。
 *
 * <p>所有能力均可按配置关闭或由业务项目覆盖同类型 Bean；不会要求业务项目扫描框架包。</p>
 */
@AutoConfiguration(after = {RedisAutoConfiguration.class, JacksonAutoConfiguration.class})
@EnableConfigurationProperties({
        FrameworkWebProperties.class,
        FrameworkLogProperties.class,
        JwtProperties.class
})
public class FrameworkAutoConfiguration {

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnMissingBean
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnProperty(prefix = "framework.web.cors", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean
    public CorsConfig corsConfig(FrameworkWebProperties properties) {
        return new CorsConfig(properties);
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnProperty(prefix = "framework.logging.trace-id", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    // 按名字匹配而不是按类型：返回类型是 FilterRegistrationBean，按类型匹配会误伤
    // 业务自己注册的其它 FilterRegistrationBean，导致 traceIdFilter 静默失效。
    @ConditionalOnMissingBean(name = "traceIdFilter")
    public FilterRegistrationBean<TraceIdFilter> traceIdFilter(FrameworkLogProperties properties) {
        FilterRegistrationBean<TraceIdFilter> registration =
                new FilterRegistrationBean<>(new TraceIdFilter(properties.getTraceId()));
        registration.setName("traceIdFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.addUrlPatterns("/*");
        return registration;
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(ObjectMapper.class)
    public LogSanitizer logSanitizer(ObjectMapper objectMapper, FrameworkLogProperties properties) {
        FrameworkLogProperties.Api api = properties.getApi();
        return new LogSanitizer(objectMapper, api.getMaxPayloadLength(), api.getExtraSensitiveKeys());
    }

    @Bean
    @ConditionalOnClass(Aspect.class)
    @ConditionalOnBean(LogSanitizer.class)
    @ConditionalOnProperty(prefix = "framework.logging.api", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public ApiLogAspect apiLogAspect(LogSanitizer sanitizer, FrameworkLogProperties properties) {
        return new ApiLogAspect(sanitizer, properties);
    }

    @Bean
    @ConditionalOnProperty(prefix = "framework.jwt", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean
    public JwtService jwtService(JwtProperties properties) {
        return new JwtService(properties);
    }

    @Bean
    @ConditionalOnClass(StringRedisTemplate.class)
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean
    public RedisUtils redisUtils(StringRedisTemplate template, ObjectMapper objectMapper) {
        return new RedisUtils(template, objectMapper);
    }

    @Bean
    @ConditionalOnClass({StringRedisTemplate.class, Aspect.class})
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean
    public RequestLockAspect requestLockAspect(StringRedisTemplate template) {
        return new RequestLockAspect(template);
    }
}
