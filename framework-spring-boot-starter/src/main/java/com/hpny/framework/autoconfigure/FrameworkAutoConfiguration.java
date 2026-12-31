package com.hpny.framework.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.core.util.HttpUtils;
import com.hpny.framework.http.FrameworkHttpProperties;
import com.hpny.framework.json.JsonUtils;
import com.hpny.framework.logging.MdcTaskDecorator;
import com.hpny.framework.security.JwtProperties;
import com.hpny.framework.security.JwtService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.task.TaskDecorator;

import java.net.http.HttpClient;

/**
 * 框架核心自动装配入口（不依赖 Web / Validation / AOP / Redis 中的任何一个）。
 *
 * <p>Web、日志脱敏、校验、Redis、分布式锁等能力分别由独立的自动装配类按 classpath 条件注册，
 * 因此引入 starter 的非 Web 应用不会被迫传递这些可选依赖。使用方仍可声明同类型 Bean 覆盖默认实现。</p>
 */
@AutoConfiguration(after = JacksonAutoConfiguration.class)
@EnableConfigurationProperties({
        FrameworkHttpProperties.class,
        JwtProperties.class
})
public class FrameworkAutoConfiguration {

    /**
     * 共享的 HTTP 客户端（未开启出站脱敏日志时的默认实现）。
     * 开启 {@code framework.http.logging.enabled=true} 时由 {@code FrameworkHttpLoggingAutoConfiguration}
     * 注册 {@code SanitizedHttpClient} 包装版本。
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "framework.http.logging", name = "enabled", havingValue = "false", matchIfMissing = true)
    public HttpClient httpClient(FrameworkHttpProperties properties) {
        return HttpUtils.newClient(properties.getConnectTimeout(), properties.isFollowRedirects());
    }

    /**
     * MDC 跨线程池透传装饰器：Spring Boot 会自动把它应用到默认的 {@code ThreadPoolTaskExecutor}，
     * 使 {@code @Async} 任务保留请求的 {@code traceId}。业务可自定义 {@link TaskDecorator} Bean 覆盖。
     */
    @Bean
    @ConditionalOnMissingBean
    public TaskDecorator mdcTaskDecorator() {
        return new MdcTaskDecorator();
    }

    /**
     * 统一 JSON 工具。直接注入容器里唯一的 {@code ObjectMapper}，因此与 RedisUtils 使用相同的序列化配置。
     * ObjectMapper 缺失时快速失败，而不是让 JSON 能力静默消失。
     */
    @Bean
    @ConditionalOnMissingBean
    public JsonUtils jsonUtils(ObjectMapper objectMapper) {
        return new JsonUtils(objectMapper);
    }

    @Bean
    @ConditionalOnProperty(prefix = "framework.jwt", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean
    public JwtService jwtService(JwtProperties properties) {
        return new JwtService(properties);
    }
}
