package com.hpny.framework.test;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 由 {@link FrameworkRedisTest} 导入：声明真实 Redis 容器，并交给 Spring Boot 的
 * {@code @ServiceConnection} 自动生成连接信息。容器的启动与停止由 Spring Boot 测试生命周期管理。
 */
@TestConfiguration(proxyBeanMethods = false)
class FrameworkRedisTestConfiguration {

    static final String IMAGE_PROPERTY = "framework.test.redis.image";
    static final String DEFAULT_IMAGE = "redis:7-alpine";
    static final int REDIS_PORT = 6379;

    @Bean
    @ServiceConnection
    GenericContainer<?> frameworkRedisTestContainer() {
        String image = System.getProperty(IMAGE_PROPERTY, DEFAULT_IMAGE);
        return new GenericContainer<>(DockerImageName.parse(image)).withExposedPorts(REDIS_PORT);
    }
}
