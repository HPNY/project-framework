package com.hpny.framework.core.cache;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * 业务对象缓存的最小契约。
 *
 * <p>只负责「按 key 存取对象」这一件事，刻意不包含 Hash / List / Set / ZSet 或分布式锁等命令——
 * 需要底层命令时使用 {@code RedisUtils}。实现可以是 Redis、内存或任何其它存储，业务代码只依赖本接口。</p>
 *
 * <p>未命中返回 {@code null}；TTL 为 {@code null} 表示不过期，业务数据应尽可能设置 TTL。
 * 缓存值不允许为 {@code null}。失败语义：<b>序列化</b>失败（对象无法转成 JSON）抛
 * {@link IllegalArgumentException}，<b>反序列化</b>失败（缓存内容不是合法 JSON 或类型不匹配）抛
 * {@link IllegalStateException}；两者都不会静默吞掉，调用方按需要分别捕获。</p>
 *
 * <p>{@link #getOrLoad} 额外保证：同一 key 并发未命中时，实现会在本进程内只调用一次 loader。
 * 该保证不涉及跨实例；需要跨实例去重时必须自行协调，本框架不做。</p>
 */
public interface CacheService {

    /**
     * 读取对象。
     *
     * @param key  缓存 key，不能为 {@code null}
     * @param type 目标类型，不能为 {@code null}
     * @return 反序列化后的对象；key 不存在时返回 {@code null}
     * @throws IllegalStateException 缓存内容无法反序列化
     */
    <T> T get(String key, Class<T> type);

    /**
     * 写入对象。
     *
     * @param key   缓存 key，不能为 {@code null}
     * @param value 缓存值，不能为 {@code null}
     * @param ttl   存活时间，{@code null} 表示不过期；非 null 时至少为 1 毫秒
     * @throws IllegalArgumentException ttl 为 0、负数或不足 1 毫秒，或 value 无法序列化为 JSON
     */
    <T> void put(String key, T value, Duration ttl);

    /**
     * 删除 key；key 不存在时不做任何事。
     *
     * @param key 缓存 key，不能为 {@code null}
     */
    void evict(String key);

    /**
     * 先读缓存；未命中时调用 {@code loader} 加载并写回。
     *
     * <p>同一 key 的并发未命中在本进程内只会触发一次 {@code loader} 调用（其它调用等待后直接命中）。
     * {@code loader} 返回 {@code null} 或抛出异常时不会写入缓存，后续调用可以重试。若缓存中的值无法
     * 反序列化，实现会删除该 key 并按未命中重新加载。</p>
     *
     * @param key    缓存 key，不能为 {@code null}
     * @param type   目标类型，不能为 {@code null}
     * @param ttl    存活时间，规则同 {@link #put(String, Object, Duration)}
     * @param loader 加载函数，不能为 {@code null}
     * @return 缓存或加载得到的值；{@code loader} 返回 {@code null} 时为 {@code null}
     * @throws IllegalArgumentException ttl 为 0、负数或不足 1 毫秒
     */
    <T> T getOrLoad(String key, Class<T> type, Duration ttl, Supplier<T> loader);
}
