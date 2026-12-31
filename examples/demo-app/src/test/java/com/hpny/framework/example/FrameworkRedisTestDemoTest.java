package com.hpny.framework.example;

import com.hpny.framework.core.cache.CacheService;
import com.hpny.framework.redis.RedisUtils;
import com.hpny.framework.test.FrameworkRedisTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 演示 {@link FrameworkRedisTest}：无需手动声明容器或动态属性，测试内注入的
 * {@link CacheService} / {@link RedisUtils} 自动连向 Testcontainers 启动的真实 Redis。
 *
 * <p>没有 Docker 的环境中本测试会被自动跳过。</p>
 */
@FrameworkRedisTest
class FrameworkRedisTestDemoTest {

    @Autowired
    private CacheService cacheService;

    @Autowired
    private RedisUtils redisUtils;

    @Test
    void cacheServiceStoresAndEvictsObjectsInRealRedis() {
        DemoUser user = new DemoUser(1L, "alice");
        cacheService.put("demo:cache:user:1", user, Duration.ofMinutes(1));

        DemoUser cached = cacheService.get("demo:cache:user:1", DemoUser.class);
        assertEquals(1L, cached.getId());
        assertEquals("alice", cached.getName());

        cacheService.evict("demo:cache:user:1");
        assertNull(cacheService.get("demo:cache:user:1", DemoUser.class));
    }

    @Test
    void redisUtilsReadsAndWritesAgainstSameContainer() {
        redisUtils.set("demo:redis:greeting", "hello", 1, TimeUnit.MINUTES);
        assertEquals("hello", redisUtils.get("demo:redis:greeting"));

        redisUtils.delete("demo:redis:greeting");
        assertNull(redisUtils.get("demo:redis:greeting"));
    }

    public static class DemoUser {
        private Long id;
        private String name;

        public DemoUser() {
        }

        public DemoUser(Long id, String name) {
            this.id = id;
            this.name = name;
        }

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }
}
