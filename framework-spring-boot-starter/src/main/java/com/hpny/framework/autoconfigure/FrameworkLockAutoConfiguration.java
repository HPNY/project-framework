package com.hpny.framework.autoconfigure;

import com.hpny.framework.lock.RequestLockAspect;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * {@code @RequestLock} 切面自动装配；需要 spring-data-redis、AspectJ 与容器里的
 * {@code StringRedisTemplate}。Redis 或 AOP 缺失时安静降级。
 */
@AutoConfiguration(after = RedisAutoConfiguration.class)
@ConditionalOnClass(name = {
        "org.springframework.data.redis.core.StringRedisTemplate",
        "org.aspectj.lang.annotation.Aspect"
})
public class FrameworkLockAutoConfiguration {

    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean
    public RequestLockAspect requestLockAspect(StringRedisTemplate template) {
        return new RequestLockAspect(template);
    }
}
