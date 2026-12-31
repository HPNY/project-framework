package com.hpny.framework.test;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.DockerClientFactory;

/**
 * 在测试类加载 Spring 上下文之前判断是否有可用的 Docker；没有则跳过，避免在无 Docker 的
 * 开发机或环境中直接失败。
 */
final class DockerAvailableCondition implements ExecutionCondition {

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        if (DockerClientFactory.instance().isDockerAvailable()) {
            return ConditionEvaluationResult.enabled("Docker 可用，运行 @FrameworkRedisTest");
        }
        return ConditionEvaluationResult.disabled(
                "未检测到可用的 Docker 环境，跳过 @FrameworkRedisTest；请启动 Docker 后重跑，"
                        + "或改用已有 Redis 编写 @SpringBootTest");
    }
}
