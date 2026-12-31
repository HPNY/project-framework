package com.hpny.framework.cache;

import com.hpny.framework.core.cache.CacheService;
import com.hpny.framework.redis.RedisUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * 基于 {@link RedisUtils} 的 {@link CacheService} 实现。
 *
 * <p>序列化直接复用 {@code RedisUtils} 及其注入的 {@link com.fasterxml.jackson.databind.ObjectMapper}，
 * 与框架其它 JSON 能力保持同一套策略。持久化格式是 JSON 字符串，因此业务实体需要是无参构造的 POJO。</p>
 *
 * <p><b>并发加载</b>：{@link #getOrLoad} 用固定条数的 striped {@link ReentrantLock} 做进程内
 * single-flight——同一 key 的并发未命中只会调用一次 loader。这是 JVM 内的保证，多实例部署时仍可能
 * 各自加载一次；跨实例去重需要 Redis 分布式锁等额外协调，本实现刻意不做。</p>
 */
public class RedisCacheService implements CacheService {

    private static final Logger log = LoggerFactory.getLogger(RedisCacheService.class);
    private static final int STRIPE_COUNT = 64;

    private final RedisUtils redisUtils;
    private final ReentrantLock[] locks = new ReentrantLock[STRIPE_COUNT];

    public RedisCacheService(RedisUtils redisUtils) {
        this.redisUtils = Objects.requireNonNull(redisUtils, "redisUtils 不能为 null");
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new ReentrantLock();
        }
    }

    @Override
    public <T> T get(String key, Class<T> type) {
        return redisUtils.getObject(requireKey(key), Objects.requireNonNull(type, "type 不能为 null"));
    }

    @Override
    public <T> void put(String key, T value, Duration ttl) {
        requireKey(key);
        Objects.requireNonNull(value, "value 不能为 null");
        requireValidTtl(ttl);
        if (ttl == null) {
            redisUtils.setObject(key, value);
        } else {
            redisUtils.setObject(key, value, ttl.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    @Override
    public void evict(String key) {
        redisUtils.delete(requireKey(key));
    }

    @Override
    public <T> T getOrLoad(String key, Class<T> type, Duration ttl, Supplier<T> loader) {
        requireKey(key);
        Objects.requireNonNull(type, "type 不能为 null");
        requireValidTtl(ttl);
        Objects.requireNonNull(loader, "loader 不能为 null");

        T cached = readQuietly(key, type);
        if (cached != null) {
            return cached;
        }

        ReentrantLock lock = lockFor(key);
        lock.lock();
        try {
            cached = readQuietly(key, type);
            if (cached != null) {
                return cached;
            }
            T loaded = loader.get();
            if (loaded != null) {
                put(key, loaded, ttl);
            }
            return loaded;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 坏 JSON 视作未命中：删除该 key 并交给调用方重新加载，避免单条脏数据造成持续报错。
     */
    private <T> T readQuietly(String key, Class<T> type) {
        try {
            return get(key, type);
        } catch (IllegalStateException ex) {
            log.warn("缓存值无法反序列化, 已删除并按未命中重新加载, key={}", key, ex);
            evict(key);
            return null;
        }
    }

    private static String requireKey(String key) {
        return Objects.requireNonNull(key, "key 不能为 null");
    }

    private static void requireValidTtl(Duration ttl) {
        if (ttl != null && ttl.toMillis() <= 0) {
            throw new IllegalArgumentException("ttl 必须至少为 1 毫秒, 或传 null 表示不过期");
        }
    }

    private ReentrantLock lockFor(String key) {
        return locks[Math.floorMod(key.hashCode(), locks.length)];
    }
}
