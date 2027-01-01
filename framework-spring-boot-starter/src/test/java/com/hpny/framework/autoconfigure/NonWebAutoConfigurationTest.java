package com.hpny.framework.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.logging.LogSanitizer;
import com.hpny.framework.redis.RedisUtils;
import com.hpny.framework.validation.ValidationUtils;
import com.hpny.framework.web.GlobalExceptionHandler;
import com.hpny.framework.web.ValidationExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.task.TaskDecorator;

import java.net.http.HttpClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 证明非 Web 应用在 classpath 中没有 Web / Validation / AOP / Redis（以及对应 starter）时仍能启动：
 * 这些依赖在 starter 中是 optional，自动装配按 classpath 条件安静降级。
 */
class NonWebAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withConfiguration(AutoConfigurations.of(
                    FrameworkAutoConfiguration.class,
                    FrameworkWebAutoConfiguration.class,
                    FrameworkLoggingAutoConfiguration.class,
                    FrameworkHttpLoggingAutoConfiguration.class,
                    FrameworkValidationAutoConfiguration.class,
                    FrameworkValidationWebAutoConfiguration.class,
                    FrameworkRedisAutoConfiguration.class,
                    FrameworkLockAutoConfiguration.class));

    @Test
    void startsWithoutWebValidationAspectJAndRedisClasses() {
        runner.withClassLoader(new FilteredClassLoader(
                        "org.springframework.web",
                        "jakarta.servlet",
                        "jakarta.validation",
                        "org.aspectj",
                        "org.springframework.data.redis"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(TaskDecorator.class);
                    assertThat(context).hasSingleBean(HttpClient.class);
                    assertThat(context).doesNotHaveBean(GlobalExceptionHandler.class);
                    assertThat(context).doesNotHaveBean(ValidationExceptionHandler.class);
                    assertThat(context).doesNotHaveBean(LogSanitizer.class);
                    assertThat(context).doesNotHaveBean(ValidationUtils.class);
                    assertThat(context).doesNotHaveBean(RedisUtils.class);
                });
    }
}
