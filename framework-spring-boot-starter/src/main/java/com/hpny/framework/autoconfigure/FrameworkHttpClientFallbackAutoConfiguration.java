package com.hpny.framework.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.core.util.HttpUtils;
import com.hpny.framework.http.FrameworkHttpProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.net.http.HttpClient;

/**
 * 出站 HTTP 客户端的兜底装配：保证 {@code framework.http.logging.enabled=true} 时容器里
 * <b>始终</b>有一个 {@code HttpClient} Bean。
 *
 * <p>背景：默认客户端由 {@link FrameworkAutoConfiguration} 在日志关闭时注册；开启日志后，
 * {@link FrameworkHttpLoggingAutoConfiguration} 才有机会注册脱敏客户端，但该类要求 classpath 存在
 * spring-web（{@code MultipartFile}）与 Servlet API，非 Web 应用里这些可选依赖缺失，整个类被跳过。
 * 结果就是“开关打开 → 两个 Bean 都不注册 → 注入 HttpClient 的 Bean 启动失败”。</p>
 *
 * <p>本类只依赖 Jackson（{@code ObjectMapper}）与 HTTP 客户端，因此在非 Web 应用中同样生效：
 * 脱敏客户端可用时由 {@code @ConditionalOnMissingBean(HttpClient.class)} 让位，
 * 否则提供普通客户端。业务自定义的 {@code HttpClient} Bean 依旧优先。</p>
 */
@AutoConfiguration(after = {FrameworkAutoConfiguration.class, FrameworkHttpLoggingAutoConfiguration.class})
@ConditionalOnClass(name = {
        "com.fasterxml.jackson.databind.ObjectMapper",
        "java.net.http.HttpClient"
})
@EnableConfigurationProperties(FrameworkHttpProperties.class)
public class FrameworkHttpClientFallbackAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(HttpClient.class)
    @ConditionalOnProperty(prefix = "framework.http.logging", name = "enabled", havingValue = "true")
    public HttpClient fallbackHttpClient(FrameworkHttpProperties properties) {
        return HttpUtils.newClient(properties.getConnectTimeout(), properties.isFollowRedirects());
    }
}
