package com.hpny.framework.example;

import com.hpny.framework.test.FrameworkRedisTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futures.add(pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return mockMvc.perform(post("/api/demo/lock")
                                    .param("orderId", "order-1")
                                    .param("sleepMs", "400"))
                            .andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(10, TimeUnit.SECONDS));
            }
            assertEquals(1, statuses.stream().filter(status -> status == 200).count(), statuses.toString());
            assertEquals(1, statuses.stream().filter(status -> status == 429).count(), statuses.toString());
            assertTrue(statuses.contains(200) && statuses.contains(429), statuses.toString());
        } finally {
            pool.shutdownNow();
        }
    }
}
