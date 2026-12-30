package com.hpny.framework.autoconfigure;

import com.hpny.framework.logging.FrameworkLogProperties;
import com.hpny.framework.logging.TraceIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class FrameworkAutoConfigurationTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FrameworkAutoConfiguration.class));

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

    /** 业务自定义的 TraceIdFilter，用于验证覆盖行为。 */
    static class CustomTraceIdFilter extends TraceIdFilter {
        CustomTraceIdFilter() {
            super(new FrameworkLogProperties.TraceId());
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
}
