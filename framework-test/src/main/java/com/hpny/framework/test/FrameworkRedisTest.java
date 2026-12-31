package com.hpny.framework.test;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 启动一个 Spring Boot 测试上下文，并自动提供一个基于 Testcontainers 的真实 Redis 实例。
 *
 * <p>用法与 {@link SpringBootTest} 相同，只是不再需要自行声明容器或 {@code @DynamicPropertySource}：
 * 容器默认使用 {@code redis:7-alpine} 镜像，通过 Spring Boot 的 {@code @ServiceConnection} 自动把
 * {@code spring.data.redis.host/port} 指向该容器，因此 {@code RedisUtils}、{@code CacheService}、
 * {@code @RequestLock} 等框架能力会直接连到测试容器。</p>
 *
 * <p>需要本机（或 CI）有可用的 Docker。检测不到 Docker 时，标注该注解的测试会被自动跳过而不是失败。
 * 镜像可通过系统属性 {@value FrameworkRedisTestConfiguration#IMAGE_PROPERTY} 覆盖，例如
 * {@code -Dframework.test.redis.image=redis:7.4-alpine}。</p>
 *
 * <p>该注解已包含 {@code @SpringBootTest}（默认 {@code MOCK} Web 环境）。如需
 * {@code RANDOM_PORT} 等其他环境，请在测试类上再直接标注 {@code @SpringBootTest(webEnvironment = ...)}。</p>
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@SpringBootTest
@Import(FrameworkRedisTestConfiguration.class)
@ExtendWith(DockerAvailableCondition.class)
public @interface FrameworkRedisTest {
}
