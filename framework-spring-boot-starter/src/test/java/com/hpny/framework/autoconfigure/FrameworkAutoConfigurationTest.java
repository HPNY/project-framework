package com.hpny.framework.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.function.Supplier;
import com.hpny.framework.cache.RedisCacheService;
import com.hpny.framework.core.cache.CacheService;
import com.hpny.framework.http.SanitizedHttpClient;
import com.hpny.framework.logging.FrameworkLogProperties;
import com.hpny.framework.logging.TraceIdFilter;
import com.hpny.framework.security.JwtService;
import com.hpny.framework.validation.ValidationUtils;
import com.hpny.framework.web.CorsConfig;
import com.hpny.framework.web.GlobalExceptionHandler;
import com.hpny.framework.web.ValidationExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class FrameworkAutoConfigurationTest {

    /**
     * 提供一个 {@link ObjectMapper}：真实应用里它由 {@code spring-boot-starter-web} 带来的
     * Jackson 自动配置提供，而 {@link JsonUtils} 现在是必需依赖（缺失即快速失败）。
     * 这里显式提供，避免测试上下文与真实环境产生偏差。
     */
    /** 与 {@link ObjectMapper} 同理：真实应用里由 spring-boot-starter-validation 提供。 */
    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();
    private static final String JWT_SECRET = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    FrameworkAutoConfiguration.class,
                    FrameworkWebAutoConfiguration.class,
                    FrameworkLoggingAutoConfiguration.class,
                    FrameworkHttpLoggingAutoConfiguration.class,
                    FrameworkValidationAutoConfiguration.class,
                    FrameworkValidationWebAutoConfiguration.class,
                    FrameworkRedisAutoConfiguration.class,
                    FrameworkLockAutoConfiguration.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(Validator.class, () -> VALIDATOR);

    @Test
    void registersTraceIdFilterByDefault() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(FilterRegistrationBean.class);
            FilterRegistrationBean<?> registration =
                    context.getBean("traceIdFilter", FilterRegistrationBean.class);
            assertThat(registration.getFilter()).isInstanceOf(TraceIdFilter.class);
        });
    }

    /**
     * {@code traceIdFilter} 是框架里唯一按名字而不是按类型让位的 Bean：返回类型是
     * {@code FilterRegistrationBean}，按类型匹配会误伤业务自己注册的其它 Filter。
     * 这里验证业务自定义的同名 Bean 确实生效，而不是被框架覆盖成两个。
     */
    @Test
    void yieldsToUserDefinedTraceIdFilter() {
        runner.withUserConfiguration(UserTraceIdFilterConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(FilterRegistrationBean.class);
                    FilterRegistrationBean<?> registration =
                            context.getBean("traceIdFilter", FilterRegistrationBean.class);
                    assertThat(registration.getFilter())
                            .as("业务自定义的 filter 必须生效，而不是被框架覆盖")
                            .isInstanceOf(CustomTraceIdFilter.class);
                });
    }

    @Test
    void traceIdFilterCanBeDisabled() {
        runner.withPropertyValues("framework.logging.trace-id.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean("traceIdFilter"));
    }

    @Test
    void failsFastWhenObjectMapperIsMissing() {
        // LogSanitizer 与 ApiLogAspect 依赖 ObjectMapper，且不再用 @ConditionalOnBean 门控：
        // 缺失时必须快速失败，而不是让日志能力无声消失
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(FrameworkAutoConfiguration.class))
                .withBean(Validator.class, () -> VALIDATOR)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void registersHttpClientBean() {
        // HttpClient 内部持有连接池与选择器线程，必须作为单例复用而不是每次新建
        runner.run(context -> assertThat(context).hasSingleBean(HttpClient.class));
    }

    @Test
    void httpClientBeanCanBeOverridden() {
        runner.withUserConfiguration(UserHttpClientConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(HttpClient.class);
                    assertThat(context.getBean(HttpClient.class)).isSameAs(UserHttpClientConfiguration.CLIENT);
                });
    }

    @Test
    void httpClientIsNotSanitizedByDefault() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(HttpClient.class);
            assertThat(context.getBean(HttpClient.class)).isNotInstanceOf(SanitizedHttpClient.class);
        });
    }

    @Test
    void registersSanitizedHttpClientWhenLoggingEnabled() {
        runner.withPropertyValues("framework.http.logging.enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(HttpClient.class);
                    assertThat(context.getBean(HttpClient.class)).isInstanceOf(SanitizedHttpClient.class);
                });
    }

    @Test
    void registersCacheServiceWhenRedisIsPresent() {
        runner.withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(CacheService.class);
                    assertThat(context.getBean(CacheService.class)).isInstanceOf(RedisCacheService.class);
                });
    }

    @Test
    void doesNotRegisterCacheServiceWithoutRedis() {
        // 与 RedisUtils 一致：Redis 是可选依赖，缺失时安静降级，而不是让启动失败
        runner.run(context -> assertThat(context).doesNotHaveBean(CacheService.class));
    }

    @Test
    void yieldsToUserDefinedCacheService() {
        runner.withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .withUserConfiguration(UserCacheServiceConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(CacheService.class);
                    assertThat(context.getBean(CacheService.class))
                            .isSameAs(UserCacheServiceConfiguration.SERVICE);
                });
    }

    @Test
    void registersCorsConfigOnlyWhenEnabledAndValid() {
        runner.run(context -> assertThat(context).doesNotHaveBean(CorsConfig.class));

        runner.withPropertyValues("framework.web.cors.enabled=true",
                        "framework.web.cors.allowed-origin-patterns=https://admin.example.com")
                .run(context -> assertThat(context).hasSingleBean(CorsConfig.class));

        runner.withPropertyValues("framework.web.cors.enabled=true",
                        "framework.web.cors.allowed-origin-patterns=*",
                        "framework.web.cors.allow-credentials=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void registersJwtServiceOnlyWhenEnabledWithValidSecret() {
        runner.run(context -> assertThat(context).doesNotHaveBean(JwtService.class));

        runner.withPropertyValues("framework.jwt.enabled=true", "framework.jwt.secret=" + JWT_SECRET)
                .run(context -> assertThat(context).hasSingleBean(JwtService.class));

        runner.withPropertyValues("framework.jwt.enabled=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void registersValidationBeansWhenValidationIsOnClasspath() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(ValidationUtils.class);
            assertThat(context).hasSingleBean(ValidationExceptionHandler.class);
            assertThat(context).hasSingleBean(GlobalExceptionHandler.class);
        });
    }

    @Test
    void webStillStartsWithoutValidationClasses() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        FrameworkAutoConfiguration.class,
                        FrameworkWebAutoConfiguration.class,
                        FrameworkValidationAutoConfiguration.class,
                        FrameworkValidationWebAutoConfiguration.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withClassLoader(new FilteredClassLoader("jakarta.validation"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(GlobalExceptionHandler.class);
                    assertThat(context).doesNotHaveBean(ValidationExceptionHandler.class);
                    assertThat(context).doesNotHaveBean(ValidationUtils.class);
                });
    }

    /** 业务自定义的 TraceIdFilter，用于验证覆盖行为。 */
    static class CustomTraceIdFilter extends TraceIdFilter {
        CustomTraceIdFilter() {
            super(new FrameworkLogProperties.TraceId());
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class UserHttpClientConfiguration {

        static final HttpClient CLIENT = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(1))
                .build();

        @Bean
        HttpClient httpClient() {
            return CLIENT;
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class UserTraceIdFilterConfiguration {

        @Bean
        FilterRegistrationBean<TraceIdFilter> traceIdFilter() {
            FilterRegistrationBean<TraceIdFilter> registration =
                    new FilterRegistrationBean<>(new CustomTraceIdFilter());
            registration.setName("traceIdFilter");
            return registration;
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class UserCacheServiceConfiguration {

        static final CacheService SERVICE = new CacheService() {
            @Override
            public <T> T get(String key, Class<T> type) {
                return null;
            }

            @Override
            public <T> void put(String key, T value, Duration ttl) {
                // 测试替身，无需实现
            }

            @Override
            public void evict(String key) {
                // 测试替身，无需实现
            }

            @Override
            public <T> T getOrLoad(String key, Class<T> type, Duration ttl, Supplier<T> loader) {
                return loader.get();
            }
        };

        @Bean
        CacheService cacheService() {
            return SERVICE;
        }
    }
}
