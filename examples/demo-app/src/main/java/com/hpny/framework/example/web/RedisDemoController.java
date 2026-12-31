package com.hpny.framework.example.web;

import com.hpny.framework.lock.RequestKeyParam;
import com.hpny.framework.lock.RequestLock;
import com.hpny.framework.logging.ApiLog;
import com.hpny.framework.redis.RedisUtils;
import com.hpny.framework.web.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

/**
 * 演示 {@link RedisUtils} 与 {@link RequestLock} 的可 curl 端点。
 *
 * <p>调用这些端点需要可用的 Redis（例如本地 6379，或通过 {@code spring.data.redis.*} 指定）。</p>
 */
@RestController
@RequestMapping("/api/demo")
public class RedisDemoController {

    private static final String KEY_PREFIX = "demo:redis:";

    private final RedisUtils redisUtils;

    public RedisDemoController(RedisUtils redisUtils) {
        this.redisUtils = redisUtils;
    }

    /**
     * 写入一个 5 分钟过期的字符串：{@code curl -X POST "http://localhost:8080/api/demo/redis?key=greeting&value=hello"}。
     */
    @PostMapping("/redis")
    @ApiLog
    public ApiResponse<String> set(@RequestParam("key") String key, @RequestParam("value") String value) {
        redisUtils.set(KEY_PREFIX + key, value, 5, TimeUnit.MINUTES);
        return ApiResponse.success("OK");
    }

    /**
     * 读取字符串：{@code curl "http://localhost:8080/api/demo/redis?key=greeting"}；不存在时 result 为 null。
     */
    @GetMapping("/redis")
    @ApiLog
    public ApiResponse<String> get(@RequestParam("key") String key) {
        return ApiResponse.success(redisUtils.get(KEY_PREFIX + key));
    }

    /**
     * 演示 {@link RequestLock} 防重提交：同一 orderId 的并发调用只有一个进入，其余返回 429 / 10429。
     * 可传 sleepMs 模拟耗时以观察并发互斥，最长 5000 毫秒。
     */
    @PostMapping("/lock")
    @ApiLog
    @RequestLock(prefix = "demo-lock", expire = 10)
    public ApiResponse<String> locked(@RequestKeyParam("orderId") @RequestParam("orderId") String orderId,
                                      @RequestParam(name = "sleepMs", defaultValue = "0") long sleepMs) {
        if (sleepMs > 0) {
            try {
                Thread.sleep(Math.min(sleepMs, 5000L));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
        return ApiResponse.success("已获取锁并完成: " + orderId);
    }
}
