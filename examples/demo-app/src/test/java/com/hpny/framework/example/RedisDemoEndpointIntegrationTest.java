package com.hpny.framework.example;

import com.hpny.framework.test.FrameworkRedisTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 在真实 Redis（Testcontainers）上验证 RedisUtils 与 @RequestLock 的演示端点；无 Docker 时自动跳过。
 */
@FrameworkRedisTest
@AutoConfigureMockMvc
class RedisDemoEndpointIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Test
    void redisEndpointsWriteAndReadValue() throws Exception {
        mockMvc.perform(post("/api/demo/redis").param("key", "greeting").param("value", "hello"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("OK"));

        mockMvc.perform(get("/api/demo/redis").param("key", "greeting"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("hello"));

        mockMvc.perform(get("/api/demo/redis").param("key", "missing"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value(nullValue()));
    }

    @Test
    void lockEndpointAllowsOnlyOneConcurrentRequestPerOrderId() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            // 先让持锁请求进入并确认 Redis 中已出现锁 key，再发第二个请求：
            // 不依赖固定时间窗口，避免慢机器上两个请求先后获得锁导致偶发失败。
            Future<Integer> holder = pool.submit(() -> mockMvc.perform(post("/api/demo/lock")
                            .param("orderId", "order-1")
                            .param("sleepMs", "2000"))
                    .andReturn().getResponse().getStatus());
            awaitLockAcquired();

            mockMvc.perform(post("/api/demo/lock")
                            .param("orderId", "order-1")
                            .param("sleepMs", "0"))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("10429"));

            assertEquals(200, holder.get(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void lockIsReleasedAfterRequestCompletes() throws Exception {
        // 同一 orderId 连续两次调用都应成功：第一次执行完后必须释放锁。
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/demo/lock")
                            .param("orderId", "order-release")
                            .param("sleepMs", "0"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("10000"));
        }
    }

    private void awaitLockAcquired() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (!redisTemplate.keys("demo-lock:*").isEmpty()) {
                return;
            }
            Thread.sleep(10);
        }
        fail("等待 Redis 中出现 demo-lock 锁 key 超时");
    }
}
