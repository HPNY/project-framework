package com.hpny.framework.test;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.testcontainers.containers.GenericContainer;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
