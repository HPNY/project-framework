package com.hpny.framework.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.autoconfigure.FrameworkAutoConfiguration;
import com.hpny.framework.autoconfigure.FrameworkHttpClientFallbackAutoConfiguration;
import com.hpny.framework.autoconfigure.FrameworkHttpLoggingAutoConfiguration;
import com.hpny.framework.autoconfigure.FrameworkLoggingAutoConfiguration;
import com.hpny.framework.logging.LogSanitizer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.net.http.HttpClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 开启出站 HTTP 日志时，无论脱敏器是否可用、是否缺少 spring-web / Servlet API，
 * 容器里都必须有且只有一个可注入的 HttpClient Bean。
 *
 * <p>回退客户端由 {@code FrameworkHttpClientFallbackAutoConfiguration} 提供，它只依赖 Jackson，
 * 因此非 Web 应用（classpath 上没有 {@code MultipartFile}）也能注册成功。</p>
 */
class FrameworkHttpLoggingFallbackTest {

    @Test
    void keepsPlainHttpClientWhenServletApiIsMissing() {
        new ApplicationContextRunner()
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withConfiguration(AutoConfigurations.of(
                        FrameworkAutoConfiguration.class,
                        FrameworkLoggingAutoConfiguration.class,
                        FrameworkHttpClientFallbackAutoConfiguration.class,
                        FrameworkHttpLoggingAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader("jakarta.servlet"))
                .withPropertyValues("framework.http.logging.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(LogSanitizer.class);
                    assertThat(context).hasSingleBean(HttpClient.class);
                    assertThat(context.getBean(HttpClient.class)).isNotInstanceOf(SanitizedHttpClient.class);
                });
    }

    @Test
    void keepsPlainHttpClientWhenSpringWebIsMissing() {
        // 非 Web 应用：classpath 上没有 spring-web（MultipartFile），
        // FrameworkHttpLoggingAutoConfiguration 整体被跳过，必须由兜底配置提供客户端。
        new ApplicationContextRunner()
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withConfiguration(AutoConfigurations.of(
                        FrameworkAutoConfiguration.class,
                        FrameworkLoggingAutoConfiguration.class,
                        FrameworkHttpClientFallbackAutoConfiguration.class,
                        FrameworkHttpLoggingAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader("org.springframework.web"))
                .withPropertyValues("framework.http.logging.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(LogSanitizer.class);
                    assertThat(context).hasSingleBean(HttpClient.class);
                    assertThat(context.getBean(HttpClient.class)).isNotInstanceOf(SanitizedHttpClient.class);
                });
    }
}
