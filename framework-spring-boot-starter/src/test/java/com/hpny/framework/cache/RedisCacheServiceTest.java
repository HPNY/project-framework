package com.hpny.framework.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.redis.RedisUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisCacheServiceTest {

    private static final Duration TTL = Duration.ofMinutes(5);
    private static final long TTL_MILLIS = 300_000L;

    private StringRedisTemplate template;
    private ValueOperations<String, String> valueOps;
    private RedisCacheService cacheService;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        template = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(valueOps);
        RedisUtils redisUtils = new RedisUtils(template, new ObjectMapper());
        cacheService = new RedisCacheService(redisUtils);
    }

    @Test
    void getPutsJsonAndPassesTtl() {
        Map<String, String> store = connectToStore();

        cacheService.put("user:1", new DemoUser(1L, "alice"), TTL);

        assertEquals("{\"id\":1,\"name\":\"alice\"}", store.get("user:1"));
        verify(valueOps).set("user:1", "{\"id\":1,\"name\":\"alice\"}", TTL_MILLIS, TimeUnit.MILLISECONDS);

        DemoUser loaded = cacheService.get("user:1", DemoUser.class);
        assertEquals(1L, loaded.getId());
        assertEquals("alice", loaded.getName());
        assertNull(cacheService.get("missing", DemoUser.class));
    }

    @Test
    void putWithoutTtlUsesPlainSet() {
        connectToStore();

        cacheService.put("user:1", new DemoUser(1L, "alice"), null);

        verify(valueOps).set(eq("user:1"), contains("\"id\":1"));
        verify(valueOps, never()).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class,
                () -> cacheService.put("k", new DemoUser(1L, "a"), Duration.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> cacheService.put("k", new DemoUser(1L, "a"), Duration.ofNanos(1)));
        assertThrows(IllegalArgumentException.class,
                () -> cacheService.put("k", new DemoUser(1L, "a"), Duration.ofMillis(-1)));
        assertThrows(NullPointerException.class, () -> cacheService.put("k", null, TTL));
        assertThrows(NullPointerException.class, () -> cacheService.get(null, DemoUser.class));
        assertThrows(NullPointerException.class, () -> cacheService.get("k", null));
        assertThrows(NullPointerException.class, () -> cacheService.put(null, new DemoUser(1L, "a"), TTL));
        assertThrows(NullPointerException.class, () -> cacheService.evict(null));
        assertThrows(NullPointerException.class,
                () -> cacheService.getOrLoad("k", DemoUser.class, TTL, null));
        assertThrows(IllegalArgumentException.class,
                () -> cacheService.getOrLoad("k", DemoUser.class, Duration.ZERO, DemoUser::new));
    }

    @Test
    void evictDeletesKey() {
        Map<String, String> store = connectToStore();
        cacheService.put("user:1", new DemoUser(1L, "alice"), TTL);

        cacheService.evict("user:1");

        assertNull(cacheService.get("user:1", DemoUser.class));
        assertFalse(store.containsKey("user:1"));
        verify(template).delete("user:1");
    }

    @Test
    void getOrLoadLoadsOnceSequentially() {
        connectToStore();
        AtomicInteger loads = new AtomicInteger();
        Supplier<DemoUser> loader = () -> {
            loads.incrementAndGet();
            return new DemoUser(7L, "loaded");
        };

        DemoUser first = cacheService.getOrLoad("user:7", DemoUser.class, TTL, loader);
        DemoUser second = cacheService.getOrLoad("user:7", DemoUser.class, TTL, loader);

        assertEquals(7L, first.getId());
        assertEquals(7L, second.getId());
        assertEquals(1, loads.get());
        verify(valueOps).set(eq("user:7"), contains("\"id\":7"), eq(TTL_MILLIS), eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void getOrLoadCallsLoaderOnceUnderConcurrency() throws Exception {
        connectToStore();
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            AtomicInteger loads = new AtomicInteger();
            List<Future<DemoUser>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return cacheService.getOrLoad("user:7", DemoUser.class, TTL, () -> {
                        loads.incrementAndGet();
                        sleepQuietly(30);
                        return new DemoUser(7L, "loaded");
                    });
                }));
            }
            start.countDown();
            for (Future<DemoUser> future : futures) {
                assertEquals(7L, future.get(5, TimeUnit.SECONDS).getId());
            }
            assertEquals(1, loads.get());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void getOrLoadDoesNotCacheNullResult() {
        connectToStore();
        AtomicInteger loads = new AtomicInteger();
        Supplier<DemoUser> loader = () -> {
            loads.incrementAndGet();
            return null;
        };

        assertNull(cacheService.getOrLoad("user:7", DemoUser.class, TTL, loader));
        assertNull(cacheService.getOrLoad("user:7", DemoUser.class, TTL, loader));

        assertEquals(2, loads.get());
        verify(valueOps, never()).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
        verify(valueOps, never()).set(anyString(), anyString());
    }

    @Test
    void getOrLoadDoesNotCacheFailureAndReleasesLock() throws Exception {
        connectToStore();
        assertThrows(IllegalStateException.class, () -> cacheService.getOrLoad("user:7", DemoUser.class, TTL,
                () -> {
                    throw new IllegalStateException("boom");
                }));

        // 换一个线程重试：如果失败路径没有释放锁，这里会阻塞到超时
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            DemoUser loaded = pool.submit(() -> cacheService.getOrLoad("user:7", DemoUser.class, TTL,
                    () -> new DemoUser(7L, "ok"))).get(5, TimeUnit.SECONDS);
            assertEquals("ok", loaded.getName());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void getFailsLoudlyOnCorruptJson() {
        Map<String, String> store = connectToStore();
        store.put("user:7", "{not-json");

        assertThrows(IllegalStateException.class, () -> cacheService.get("user:7", DemoUser.class));
        assertTrue(store.containsKey("user:7"), "get() 遇到损坏数据不应静默删除 key");
    }

    @Test
    void getOrLoadWithNullTtlWritesWithoutExpiry() {
        Map<String, String> store = connectToStore();

        DemoUser loaded = cacheService.getOrLoad("user:7", DemoUser.class, null,
                () -> new DemoUser(7L, "loaded"));

        assertEquals("loaded", loaded.getName());
        assertEquals("{\"id\":7,\"name\":\"loaded\"}", store.get("user:7"));
        verify(valueOps).set(eq("user:7"), contains("\"id\":7"));
        verify(valueOps, never()).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
    }

    @Test
    void getOrLoadWithNullLoaderResultStillEvictsCorruptValue() {
        Map<String, String> store = connectToStore();
        store.put("user:7", "{not-json");

        DemoUser loaded = cacheService.getOrLoad("user:7", DemoUser.class, TTL, () -> null);

        assertNull(loaded);
        assertFalse(store.containsKey("user:7"));
        verify(template).delete("user:7");
    }

    @Test
    void putRejectsValueThatCannotBeSerializedWithoutWriting() {
        connectToStore();

        assertThrows(IllegalArgumentException.class,
                () -> cacheService.put("user:7", new Unserializable(), TTL));

        verify(valueOps, never()).set(anyString(), anyString());
        verify(valueOps, never()).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
    }

    @Test
    void acceptsMinimumOneMillisecondTtl() {
        connectToStore();

        cacheService.put("user:7", new DemoUser(7L, "loaded"), Duration.ofMillis(1));

        verify(valueOps).set(eq("user:7"), contains("\"id\":7"), eq(1L), eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void getOrLoadSelfHealsCorruptJson() {
        Map<String, String> store = connectToStore();
        store.put("user:7", "{not-json");
        AtomicInteger loads = new AtomicInteger();

        DemoUser loaded = cacheService.getOrLoad("user:7", DemoUser.class, TTL, () -> {
            loads.incrementAndGet();
            return new DemoUser(7L, "recovered");
        });

        assertEquals("recovered", loaded.getName());
        assertEquals(1, loads.get());
        assertTrue(store.containsKey("user:7"));

        DemoUser second = cacheService.getOrLoad("user:7", DemoUser.class, TTL, () -> {
            loads.incrementAndGet();
            return new DemoUser(7L, "should-not-load");
        });
        assertEquals("recovered", second.getName());
        assertEquals(1, loads.get());
    }

    @Test
    void getOrLoadWritesCachedValueWithoutLoadingAgain() {
        connectToStore();
        cacheService.put("user:7", new DemoUser(7L, "cached"), TTL);
        AtomicInteger loads = new AtomicInteger();

        DemoUser loaded = cacheService.getOrLoad("user:7", DemoUser.class, TTL, () -> {
            loads.incrementAndGet();
            return new DemoUser(7L, "loaded");
        });

        assertEquals("cached", loaded.getName());
        assertEquals(0, loads.get());
    }

    /**
     * 把 mock 的 ValueOperations 接到一个内存 Map 上，让「写进去再读出来」的断言接近真实 Redis 行为。
     */
    private Map<String, String> connectToStore() {
        Map<String, String> store = new ConcurrentHashMap<>();
        when(valueOps.get(anyString())).thenAnswer(invocation -> store.get(invocation.getArgument(0)));
        when(template.delete(anyString()))
                .thenAnswer(invocation -> store.remove(invocation.getArgument(0)) != null);
        doAnswer(invocation -> {
            store.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(valueOps).set(anyString(), anyString());
        doAnswer(invocation -> {
            store.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(valueOps).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
        return store;
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("线程被中断", ex);
        }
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

    public static class Unserializable {
        public String getValue() {
            throw new IllegalStateException("boom");
        }
    }
}
