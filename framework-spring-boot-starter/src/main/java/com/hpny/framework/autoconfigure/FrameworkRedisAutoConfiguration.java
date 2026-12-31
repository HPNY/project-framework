package com.hpny.framework.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.cache.RedisCacheService;
import com.hpny.framework.core.cache.CacheService;
import com.hpny.framework.redis.RedisUtils;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Redis 工具与缓存抽象自动装配；仅当 classpath 中存在 spring-data-redis 且容器里有
 * {@code StringRedisTemplate} 时生效（Redis 对很多服务是可选能力）。
 */
@AutoConfiguration(after = RedisAutoConfiguration.class)
@ConditionalOnClass(name = {
        "org.springframework.data.redis.core.StringRedisTemplate",
        "com.fasterxml.jackson.databind.ObjectMapper"
})
public class FrameworkRedisAutoConfiguration {

    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean
    public RedisUtils redisUtils(StringRedisTemplate template, ObjectMapper objectMapper) {
        return new RedisUtils(template, objectMapper);
    }

    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean(CacheService.class)
    public CacheService cacheService(RedisUtils redisUtils) {
        return new RedisCacheService(redisUtils);
    }
}
