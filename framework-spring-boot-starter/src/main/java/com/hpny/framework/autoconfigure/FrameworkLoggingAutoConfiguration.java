package com.hpny.framework.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.logging.ApiLogAspect;
import com.hpny.framework.logging.DebugRawKeysPolicy;
import com.hpny.framework.logging.FrameworkLogProperties;
import com.hpny.framework.logging.LogSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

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

    private static final Logger log = LoggerFactory.getLogger(FrameworkLoggingAutoConfiguration.class);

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
    public ApiLogAspect apiLogAspect(LogSanitizer sanitizer, FrameworkLogProperties properties,
                                     Environment environment) {
        List<String> configured = DebugRawKeysPolicy.normalize(properties.getApi().getDebugRawKeys());
        Set<String> debugRawKeys = DebugRawKeysPolicy.resolve(environment, configured);
        if (!debugRawKeys.isEmpty()) {
            log.warn("framework.logging.api.debug-raw-keys 已生效 keys={} activeProfiles={} defaultProfiles={}："
                            + "仅限本地调试，匹配字段将输出明文，请勿在生产环境启用",
                    debugRawKeys, Arrays.toString(environment.getActiveProfiles()),
                    Arrays.toString(environment.getDefaultProfiles()));
        } else if (!configured.isEmpty()) {
            log.warn("framework.logging.api.debug-raw-keys 已配置但当前 profile 不是 dev/local，已忽略 "
                            + "keys={} activeProfiles={} defaultProfiles={}",
                    configured, Arrays.toString(environment.getActiveProfiles()),
                    Arrays.toString(environment.getDefaultProfiles()));
        }
        return new ApiLogAspect(sanitizer, properties, debugRawKeys);
    }
}
