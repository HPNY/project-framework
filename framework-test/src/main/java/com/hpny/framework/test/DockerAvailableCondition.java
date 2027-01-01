package com.hpny.framework.test;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.DockerClientFactory;

/**
 * 在测试类加载 Spring 上下文之前判断是否有可用的 Docker；没有则跳过，避免在无 Docker 的
 * 开发机或环境中直接失败。系统属性 {@value #REQUIRE_DOCKER_PROPERTY} 设为 {@code true} 时
 * 不再跳过：即使 Docker 不可用也返回 enabled，由 Testcontainers 启动容器时直接失败，
 * 防止 CI 等环境静默跳过 {@link FrameworkRedisTest} 而漏测。
 */
final class DockerAvailableCondition implements ExecutionCondition {

    static final String REQUIRE_DOCKER_PROPERTY = "framework.test.redis.require-docker";

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        boolean dockerAvailable = DockerClientFactory.instance().isDockerAvailable();
        boolean requireDocker = Boolean.parseBoolean(System.getProperty(REQUIRE_DOCKER_PROPERTY, "false"));
        return evaluate(dockerAvailable, requireDocker);
    }

    /**
     * 纯判断逻辑，便于单元测试覆盖四种组合。
     */
    static ConditionEvaluationResult evaluate(boolean dockerAvailable, boolean requireDocker) {
        if (dockerAvailable) {
            return ConditionEvaluationResult.enabled("Docker 可用，运行 @FrameworkRedisTest");
        }
        if (requireDocker) {
            return ConditionEvaluationResult.enabled(
                    "系统属性 " + REQUIRE_DOCKER_PROPERTY + " 已开启且 Docker 不可用：不跳过 @FrameworkRedisTest，"
                            + "交由 Testcontainers 启动容器时失败");
        }
        return ConditionEvaluationResult.disabled(
                "未检测到可用的 Docker 环境，跳过 @FrameworkRedisTest；请启动 Docker 后重跑，"
                        + "或改用已有 Redis 编写 @SpringBootTest");
    }
}
