package com.hpny.app;

import com.hpny.app.service.ExampleService;
import com.hpny.app.web.ExampleController;
import com.hpny.app.web.SystemController;
import com.hpny.framework.redis.RedisUtils;
import com.hpny.framework.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 上下文加载测试：验证示例应用在不连接 Redis、不启用 JWT 的默认配置下可以正常启动。
 */
@SpringBootTest
class ApplicationTests {

    @Autowired
    private ApplicationContext context;

    @Test
    void contextLoads() {
        assertNotNull(context.getBean(ExampleService.class));
        assertNotNull(context.getBean(ExampleController.class));
        assertNotNull(context.getBean(SystemController.class));
    }

    @Test
    void redisAndJwtAreDisabledByDefault() {
        // application.yml 排除 RedisAutoConfiguration 后，依赖 StringRedisTemplate 的框架 Bean 不应注册。
        assertTrue(context.getBeansOfType(RedisUtils.class).isEmpty(),
                "示例应用默认不启用 Redis，不应注册 RedisUtils");
        // framework.jwt.enabled=false 时 JwtService 不注册。
        assertTrue(context.getBeansOfType(JwtService.class).isEmpty(),
                "JWT 默认关闭，不应注册 JwtService");
    }
}
