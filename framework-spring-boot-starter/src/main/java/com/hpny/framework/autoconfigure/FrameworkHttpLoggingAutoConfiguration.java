package com.hpny.framework.autoconfigure;

import com.hpny.framework.core.util.HttpUtils;
import com.hpny.framework.http.FrameworkHttpProperties;
import com.hpny.framework.http.SanitizedHttpClient;
import com.hpny.framework.logging.LogSanitizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.net.http.HttpClient;

/**
 * 开启 {@code framework.http.logging.enabled=true} 时注册 {@link SanitizedHttpClient} 包装的
 * {@code HttpClient} Bean。需要日志脱敏器（Jackson + spring-web + Servlet API 类）可用。
 *
 * <p>普通客户端的<b>回退</b>不在这里：本类的类级条件要求 {@code MultipartFile}（属 spring-web），
 * 真正的非 Web 应用里 spring-web 缺失，整个类会被跳过，导致开启日志开关后容器里没有任何
 * {@code HttpClient} Bean。因此回退客户端由
 * {@link FrameworkHttpClientFallbackAutoConfiguration} 单独注册，它只依赖 Jackson。</p>
 */
@AutoConfiguration(after = {FrameworkAutoConfiguration.class, FrameworkLoggingAutoConfiguration.class})
@ConditionalOnClass(name = {
        "org.springframework.web.multipart.MultipartFile",
        "com.fasterxml.jackson.databind.ObjectMapper"
})
@EnableConfigurationProperties(FrameworkHttpProperties.class)
public class FrameworkHttpLoggingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(HttpClient.class)
    @ConditionalOnBean(LogSanitizer.class)
    @ConditionalOnProperty(prefix = "framework.http.logging", name = "enabled", havingValue = "true")
    public HttpClient httpClient(FrameworkHttpProperties properties, LogSanitizer sanitizer) {
        HttpClient delegate = HttpUtils.newClient(properties.getConnectTimeout(), properties.isFollowRedirects());
        return new SanitizedHttpClient(delegate, sanitizer, properties.getLogging());
    }
}
