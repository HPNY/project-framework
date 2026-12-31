package com.hpny.framework.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.logging.ApiLogAspect;
import com.hpny.framework.logging.FrameworkLogProperties;
import com.hpny.framework.logging.LogSanitizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 日志脱敏与访问日志切面自动装配。LogSanitizer 依赖 Jackson 与 spring-web（MultipartFile）/
 * Servlet API 类型，因此这里按 classpath 条件装配；这些依赖缺失时不加载日志能力，也不影响核心自动装配。
 */
@AutoConfiguration(after = JacksonAutoConfiguration.class)
@ConditionalOnClass(name = {
        "org.springframework.web.multipart.MultipartFile",
        "jakarta.servlet.http.HttpServletRequest",
        "com.fasterxml.jackson.databind.ObjectMapper"
})
@EnableConfigurationProperties(FrameworkLogProperties.class)
public class FrameworkLoggingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public LogSanitizer logSanitizer(ObjectMapper objectMapper, FrameworkLogProperties properties) {
        FrameworkLogProperties.Api api = properties.getApi();
        return new LogSanitizer(objectMapper, api.getMaxPayloadLength(), api.getExtraSensitiveKeys());
    }

    @Bean
    @ConditionalOnClass(name = "org.aspectj.lang.annotation.Aspect")
    @ConditionalOnProperty(prefix = "framework.logging.api", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public ApiLogAspect apiLogAspect(LogSanitizer sanitizer, FrameworkLogProperties properties) {
        return new ApiLogAspect(sanitizer, properties);
    }
}
