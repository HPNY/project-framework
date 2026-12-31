package com.hpny.framework.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.cache.RedisCacheService;
import com.hpny.framework.core.cache.CacheService;
import com.hpny.framework.core.util.HttpUtils;
import com.hpny.framework.http.FrameworkHttpProperties;
import com.hpny.framework.http.SanitizedHttpClient;
import com.hpny.framework.json.JsonUtils;
import com.hpny.framework.logging.ApiLogAspect;
import com.hpny.framework.logging.FrameworkLogProperties;
import com.hpny.framework.logging.LogSanitizer;
import com.hpny.framework.logging.MdcTaskDecorator;
import com.hpny.framework.logging.TraceIdFilter;
import com.hpny.framework.lock.RequestLockAspect;
import com.hpny.framework.redis.RedisUtils;
import com.hpny.framework.security.JwtProperties;
import com.hpny.framework.security.JwtService;
import com.hpny.framework.web.CorsConfig;
import com.hpny.framework.web.FrameworkWebProperties;
import com.hpny.framework.validation.ValidationUtils;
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
import org.springframework.core.task.TaskDecorator;
import org.springframework.data.redis.core.StringRedisTemplate;

import jakarta.validation.Validator;
import java.net.http.HttpClient;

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
        FrameworkHttpProperties.class,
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
     * 日志脱敏器。{@code ObjectMapper} 是<b>必需</b>依赖，缺失时快速失败并给出清晰原因——
     * 以前用 {@code @ConditionalOnBean} 门控，自动配置顺序一变就会连带 {@link ApiLogAspect}
     * 一起静默不创建，日志能力无声消失且没有任何启动告警，是最难排查的故障形态之一。
     */
    @Bean
    @ConditionalOnMissingBean
    public LogSanitizer logSanitizer(ObjectMapper objectMapper, FrameworkLogProperties properties) {
        FrameworkLogProperties.Api api = properties.getApi();
        return new LogSanitizer(objectMapper, api.getMaxPayloadLength(), api.getExtraSensitiveKeys());
    }

    /**
     * 访问日志切面。{@link LogSanitizer} 同样是必需依赖（不再用 {@code @ConditionalOnBean} 门控）。
     */
    @Bean
    @ConditionalOnClass(Aspect.class)
    @ConditionalOnProperty(prefix = "framework.logging.api", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public ApiLogAspect apiLogAspect(LogSanitizer sanitizer, FrameworkLogProperties properties) {
        return new ApiLogAspect(sanitizer, properties);
    }

    /**
     * 统一 JSON 工具。直接注入容器里唯一的 {@code ObjectMapper}，因此与
     * {@link RedisUtils} 使用完全相同的序列化配置。
     *
     * <p>这里刻意<b>不用</b> {@code @ConditionalOnBean}：它与 {@link RedisUtils} 的
     * 注入是必需依赖，缺失时应快速失败而不是让能力静默消失。</p>
     */
    @Bean
    @ConditionalOnClass(ObjectMapper.class)
    @ConditionalOnMissingBean
    public JsonUtils jsonUtils(ObjectMapper objectMapper) {
        return new JsonUtils(objectMapper);
    }

    /**
     * 编程式校验工具，支持分组校验与 Service 层手动校验。
     */
    @Bean
    @ConditionalOnClass(Validator.class)
    @ConditionalOnMissingBean
    public ValidationUtils validationUtils(Validator validator) {
        return new ValidationUtils(validator);
    }

    /**
     * 共享的 HTTP 客户端。
     *
     * <p>{@link HttpClient} 内部持有连接池与选择器线程，应当复用而不是每次新建，因此注册为单例 Bean。
     * 连接超时与是否跟随重定向来自 {@code framework.http.*}；请求超时与重试是<b>每次调用</b>的参数，
     * 刻意不放进配置（配了却不生效比不配更糟）。</p>
     */
    @Bean
    @ConditionalOnMissingBean
    public HttpClient httpClient(FrameworkHttpProperties properties, LogSanitizer sanitizer) {
        HttpClient delegate = HttpUtils.newClient(properties.getConnectTimeout(), properties.isFollowRedirects());
        if (!properties.getLogging().isEnabled()) {
            return delegate;
        }
        return new SanitizedHttpClient(delegate, sanitizer, properties.getLogging());
    }

    @Bean
    @ConditionalOnProperty(prefix = "framework.jwt", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean
    public JwtService jwtService(JwtProperties properties) {
        return new JwtService(properties);
    }

    /**
     * Redis 工具。这里的 {@code @ConditionalOnBean} 是<b>有意保留</b>的：Redis 对很多服务是可选依赖，
     * 没有 {@code StringRedisTemplate} 时应当安静地不提供这个 Bean，而不是让启动失败。
     * 这与上面日志那两个"必需依赖"的判断正好相反——区分标准是「缺了它框架还能不能正常工作」。
     */
    @Bean
    @ConditionalOnClass(StringRedisTemplate.class)
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean
    public RedisUtils redisUtils(StringRedisTemplate template, ObjectMapper objectMapper) {
        return new RedisUtils(template, objectMapper);
    }

    /**
     * 业务对象缓存。业务代码优先依赖这个抽象而不是 Redis 专用工具；{@link RedisUtils} 仍作为
     * 底层命令入口保留（Hash/List/Set/ZSet 与 getTemplate）。与 {@code RedisUtils} 一样是可选装配：
     * 没有 {@link StringRedisTemplate} 时不注册；业务可以声明自己的 {@link CacheService} 覆盖。
     */
    @Bean
    @ConditionalOnClass(StringRedisTemplate.class)
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean(CacheService.class)
    public CacheService cacheService(RedisUtils redisUtils) {
        return new RedisCacheService(redisUtils);
    }

    /** 同上：没有 Redis 时不注册分布式锁切面，属于有意的可选装配。 */
    @Bean
    @ConditionalOnClass({StringRedisTemplate.class, Aspect.class})
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean
    public RequestLockAspect requestLockAspect(StringRedisTemplate template) {
        return new RequestLockAspect(template);
    }
}
