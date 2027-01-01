package com.hpny.framework.test;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.testcontainers.containers.GenericContainer;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameworkRedisTestAnnotationTest {

    @FrameworkRedisTest
    static class SampleTest {
    }

    @Test
    void annotationComposesSpringBootTestImportAndDockerCondition() {
        assertNotNull(AnnotatedElementUtils.findMergedAnnotation(SampleTest.class, SpringBootTest.class));

        Import importAnnotation = AnnotatedElementUtils.findMergedAnnotation(SampleTest.class, Import.class);
        assertNotNull(importAnnotation, "自定义注解必须能通过元注解导入容器配置");
        assertArrayEquals(new Class<?>[]{FrameworkRedisTestConfiguration.class}, importAnnotation.value());

        Set<ExtendWith> extendWith = AnnotatedElementUtils.findMergedRepeatableAnnotations(SampleTest.class, ExtendWith.class);
        assertTrue(extendWith.stream()
                        .anyMatch(extension -> Arrays.asList(extension.value()).contains(DockerAvailableCondition.class)),
                "必须注册 Docker 可用性条件，无 Docker 时跳过");
    }

    @Test
    void importRegistersRedisContainerBeanWithoutStartingIt() {
        // 普通 AnnotationConfigApplicationContext 不会启动容器，也不需要 Docker：
        // 这里只验证元注解 @Import 在运行时确实注册了容器 Bean
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(SampleTest.class)) {
            GenericContainer<?> container = context.getBean("frameworkRedisTestContainer", GenericContainer.class);
            assertEquals(List.of(6379), container.getExposedPorts());
        }
    }

    @Test
    void containerBeanDeclaresRedisServiceConnectionName() throws Exception {
        Method beanMethod = FrameworkRedisTestConfiguration.class.getDeclaredMethod("frameworkRedisTestContainer");
        ServiceConnection serviceConnection =
                AnnotatedElementUtils.findMergedAnnotation(beanMethod, ServiceConnection.class);

        assertNotNull(serviceConnection, "容器 Bean 必须标注 @ServiceConnection");
        assertEquals("redis", serviceConnection.name(),
                "@Bean 返回 GenericContainer 时必须显式声明连接名，否则无法生成 RedisConnectionDetails");
    }

    @Test
    void dockerAvailableWithoutRequireDockerIsEnabled() {
        ConditionEvaluationResult result = DockerAvailableCondition.evaluate(true, false);

        assertFalse(result.isDisabled());
        assertTrue(result.getReason().orElseThrow().contains("Docker 可用"));
    }

    @Test
    void dockerAvailableWithRequireDockerIsEnabled() {
        ConditionEvaluationResult result = DockerAvailableCondition.evaluate(true, true);

        assertFalse(result.isDisabled());
    }

    @Test
    void dockerUnavailableWithoutRequireDockerIsDisabled() {
        ConditionEvaluationResult result = DockerAvailableCondition.evaluate(false, false);

        assertTrue(result.isDisabled());
        assertTrue(result.getReason().orElseThrow().contains("跳过 @FrameworkRedisTest"));
    }

    @Test
    void dockerUnavailableWithRequireDockerIsEnabledSoTestcontainersFailsLoudly() {
        ConditionEvaluationResult result = DockerAvailableCondition.evaluate(false, true);

        assertFalse(result.isDisabled(), "开启 require-docker 后禁止静默跳过 Redis 测试");
        assertTrue(result.getReason().orElseThrow()
                .contains(DockerAvailableCondition.REQUIRE_DOCKER_PROPERTY));
    }

    @Test
    void requireDockerPropertyNameMatchesCiFlag() {
        assertEquals("framework.test.redis.require-docker", DockerAvailableCondition.REQUIRE_DOCKER_PROPERTY);
    }
}
