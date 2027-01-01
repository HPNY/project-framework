package com.hpny.framework.redis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.autoconfigure.FrameworkRedisAutoConfiguration;
import com.hpny.framework.cache.RedisCacheService;
import com.hpny.framework.core.cache.CacheService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class FrameworkRedisAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FrameworkRedisAutoConfiguration.class))
            .withBean(ObjectMapper.class, ObjectMapper::new);

    @Test
    void registersRedisUtilsAndCacheServiceWhenTemplateIsPresent() {
        runner.withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(RedisUtils.class);
                    assertThat(context).hasSingleBean(CacheService.class);
                    assertThat(context.getBean(CacheService.class)).isInstanceOf(RedisCacheService.class);
                });
    }

    @Test
    void degradesQuietlyWithoutRedisTemplate() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(RedisUtils.class);
            assertThat(context).doesNotHaveBean(CacheService.class);
        });
    }
}
