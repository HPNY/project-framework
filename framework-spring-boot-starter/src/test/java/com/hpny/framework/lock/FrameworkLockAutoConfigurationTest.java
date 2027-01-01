package com.hpny.framework.lock;

import com.hpny.framework.autoconfigure.FrameworkLockAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class FrameworkLockAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FrameworkLockAutoConfiguration.class));

    @Test
    void registersAspectWhenRedisTemplateIsPresent() {
        runner.withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(RequestLockAspect.class);
                });
    }

    @Test
    void degradesQuietlyWithoutRedisTemplate() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(RequestLockAspect.class);
        });
    }

    @Test
    void yieldsToUserDefinedAspect() {
        RequestLockAspect customAspect = new RequestLockAspect(mock(StringRedisTemplate.class));
        runner.withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .withBean(RequestLockAspect.class, () -> customAspect)
                .run(context -> {
                    assertThat(context).hasSingleBean(RequestLockAspect.class);
                    assertThat(context.getBean(RequestLockAspect.class)).isSameAs(customAspect);
                });
    }
}
