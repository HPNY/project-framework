package com.hpny.framework.redis;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisUtilsTest {

    private StringRedisTemplate template;
    private ValueOperations<String, String> valueOps;
    private HashOperations<String, String, String> hashOps;
    private RedisUtils redisUtils;
    private ObjectMapper objectMapper;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        template = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        hashOps = mock(HashOperations.class);
        objectMapper = new ObjectMapper();
        redisUtils = new RedisUtils(template, objectMapper);
    }

    @Test
    void delegatesStringOperationsAndExpiry() {
        when(template.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("key")).thenReturn("value");
        when(valueOps.setIfAbsent("lock", "token", 30L, TimeUnit.SECONDS)).thenReturn(true);

        redisUtils.set("key", "value");
        assertEquals("value", redisUtils.get("key"));
        assertTrue(redisUtils.setIfAbsent("lock", "token", 30L, TimeUnit.SECONDS));
        redisUtils.set("ttl-key", "ttl-value", 30L, TimeUnit.SECONDS);

        verify(valueOps).set("key", "value");
        verify(valueOps).set("ttl-key", "ttl-value", 30L, TimeUnit.SECONDS);
    }

    @Test
    void delegatesHashOperations() {
        when(template.<String, String>opsForHash()).thenReturn(hashOps);
        when(hashOps.get("hash", "field")).thenReturn("value");
        Map<String, String> entries = new HashMap<>();
        entries.put("field", "value");
        when(hashOps.entries("hash")).thenReturn(entries);
        Map<String, String> values = new HashMap<>();
        values.put("field", "value");

        redisUtils.hPut("hash", "field", "value");
        redisUtils.hPutAll("hash", values);

        String value = redisUtils.hGet("hash", "field");
        Map<String, String> all = redisUtils.hGetAll("hash");
        assertEquals("value", value);
        assertEquals(entries, all);
        verify(hashOps).put("hash", "field", "value");
        verify(hashOps).putAll("hash", values);
    }

    @Test
    void storesAndReadsObjectsAsJson() {
        when(template.opsForValue()).thenReturn(valueOps);
        DemoUser user = new DemoUser(7L, "alice");

        redisUtils.setObject("user:7", user);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq("user:7"), jsonCaptor.capture());
        String json = jsonCaptor.getValue();
        assertTrue(json.contains("\"id\":7"));

        when(valueOps.get("user:7")).thenReturn(json);
        DemoUser loaded = redisUtils.getObject("user:7", DemoUser.class);
        assertEquals(7L, loaded.getId());
        assertEquals("alice", loaded.getName());
    }

    @Test
    void readsJsonListsAndHandlesMissingKeys() {
        when(template.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("users")).thenReturn("[{\"id\":1,\"name\":\"a\"},{\"id\":2,\"name\":\"b\"}]");

        List<DemoUser> users = redisUtils.getList("users", DemoUser.class);
        assertEquals(2, users.size());
        assertEquals("b", users.get(1).getName());
        assertNull(redisUtils.getObject("missing", DemoUser.class));
        assertNull(redisUtils.getList("missing", DemoUser.class));
    }

    @Test
    void malformedJsonIsReportedWithoutSwallowing() {
        when(template.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenReturn("{not-json");

        assertThrows(IllegalStateException.class, () -> redisUtils.getObject("bad", DemoUser.class));
        assertThrows(IllegalStateException.class, () -> redisUtils.getList("bad", DemoUser.class));
        verify(template, org.mockito.Mockito.never()).delete(anyString());
    }

    @Test
    void deleteOnFailureClearsDirtyObjectAndListKeysAndReturnsNull() {
        when(template.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("bad-object")).thenReturn("{not-json");
        when(valueOps.get("bad-list")).thenReturn("[{not-json]");
        when(template.delete("bad-object")).thenReturn(true);
        when(template.delete("bad-list")).thenReturn(true);

        assertNull(redisUtils.getObject("bad-object", DemoUser.class, true));
        assertNull(redisUtils.getList("bad-list", DemoUser.class, true));

        verify(template).delete("bad-object");
        verify(template).delete("bad-list");
    }

    @Test
    void deleteOnFailureFalseKeepsThrowBehavior() {
        when(template.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("bad")).thenReturn("{not-json");

        assertThrows(IllegalStateException.class, () -> redisUtils.getObject("bad", DemoUser.class, false));
        assertThrows(IllegalStateException.class, () -> redisUtils.getList("bad", DemoUser.class, false));
        verify(template, org.mockito.Mockito.never()).delete(anyString());
    }

    @Test
    void rejectsNullConstructorAndTypeArguments() {
        assertThrows(NullPointerException.class, () -> new RedisUtils(null, objectMapper));
        assertThrows(NullPointerException.class, () -> new RedisUtils(template, null));
        assertThrows(NullPointerException.class, () -> redisUtils.getObject("k", null));
        assertThrows(NullPointerException.class, () -> redisUtils.getList("k", null));
    }

    @Test
    void setObjectWithTimeoutPassesTimeoutAndUnit() {
        when(template.opsForValue()).thenReturn(valueOps);

        redisUtils.setObject("user:1", new DemoUser(1L, "a"), 30L, TimeUnit.SECONDS);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq("user:1"), jsonCaptor.capture(), eq(30L), eq(TimeUnit.SECONDS));
        assertTrue(jsonCaptor.getValue().contains("\"name\":\"a\""));
    }

    @Test
    void serializationFailureIsWrappedAsIllegalArgumentException() {
        when(template.opsForValue()).thenReturn(valueOps);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> redisUtils.setObject("bad:object", new Unserializable()));

        assertEquals("Redis JSON 序列化失败", ex.getMessage());
        verify(valueOps, org.mockito.Mockito.never()).set(anyString(), anyString());
    }

    @Test
    void shapeMismatchIsTreatedAsDeserializationFailureAndCanDeleteKey() {
        when(template.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("not-an-object")).thenReturn("[1,2]");
        when(valueOps.get("not-a-list")).thenReturn("{\"id\":1}");
        when(template.delete("not-an-object")).thenReturn(true);
        when(template.delete("not-a-list")).thenReturn(true);

        assertThrows(IllegalStateException.class,
                () -> redisUtils.getObject("not-an-object", DemoUser.class));
        assertThrows(IllegalStateException.class,
                () -> redisUtils.getList("not-a-list", DemoUser.class));
        assertNull(redisUtils.getObject("not-an-object", DemoUser.class, true));
        assertNull(redisUtils.getList("not-a-list", DemoUser.class, true));

        verify(template).delete("not-an-object");
        verify(template).delete("not-a-list");
    }

    @Test
    void readsJsonNullLiteralAsNull() {
        when(template.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("null-object")).thenReturn("null");
        when(valueOps.get("null-list")).thenReturn("null");

        assertNull(redisUtils.getObject("null-object", DemoUser.class));
        assertNull(redisUtils.getList("null-list", DemoUser.class));
    }

    @Test
    void delegatesRemainingKeyValueAndHashOperations() {
        when(template.opsForValue()).thenReturn(valueOps);
        when(template.<String, String>opsForHash()).thenReturn(hashOps);

        redisUtils.delete("k");
        redisUtils.delete(List.of("k1", "k2"));
        redisUtils.hasKey("k");
        redisUtils.expire("k", 10L, TimeUnit.SECONDS);
        redisUtils.getExpire("k", TimeUnit.SECONDS);
        redisUtils.setIfAbsent("k", "v");
        redisUtils.multiGet(List.of("k1", "k2"));
        redisUtils.multiSet(Map.of("k1", "v1"));
        redisUtils.multiSetIfAbsent(Map.of("k1", "v1"));
        redisUtils.increment("n", 2L);
        redisUtils.increment("n", 1.5d);
        redisUtils.hDelete("h", "f1", "f2");
        redisUtils.hExists("h", "f");
        redisUtils.hIncrement("h", "f", 2L);
        redisUtils.hKeys("h");

        verify(template).delete("k");
        verify(template).delete(List.of("k1", "k2"));
        verify(template).hasKey("k");
        verify(template).expire("k", 10L, TimeUnit.SECONDS);
        verify(template).getExpire("k", TimeUnit.SECONDS);
        verify(valueOps).setIfAbsent("k", "v");
        verify(valueOps).multiGet(List.of("k1", "k2"));
        verify(valueOps).multiSet(Map.of("k1", "v1"));
        verify(valueOps).multiSetIfAbsent(Map.of("k1", "v1"));
        verify(valueOps).increment("n", 2L);
        verify(valueOps).increment("n", 1.5d);
        verify(hashOps).delete("h", "f1", "f2");
        verify(hashOps).hasKey("h", "f");
        verify(hashOps).increment("h", "f", 2L);
        verify(hashOps).keys("h");
    }

    @Test
    @SuppressWarnings("unchecked")
    void delegatesListSetAndZSetOperations() {
        ListOperations<String, String> listOps = mock(ListOperations.class);
        SetOperations<String, String> setOps = mock(SetOperations.class);
        ZSetOperations<String, String> zSetOps = mock(ZSetOperations.class);
        when(template.opsForList()).thenReturn(listOps);
        when(template.opsForSet()).thenReturn(setOps);
        when(template.opsForZSet()).thenReturn(zSetOps);

        redisUtils.lLeftPush("l", "v");
        redisUtils.lLeftPushAll("l", "a", "b");
        redisUtils.lRightPush("l", "v");
        redisUtils.lRightPushAll("l", "a", "b");
        redisUtils.lRange("l", 0, -1);
        redisUtils.lLeftPop("l");
        redisUtils.lRightPop("l");
        redisUtils.lLen("l");
        redisUtils.lRemove("l", 1, "v");
        redisUtils.sAdd("s", "a", "b");
        redisUtils.sRemove("s", "a");
        redisUtils.sMembers("s");
        redisUtils.sIsMember("s", "a");
        redisUtils.sSize("s");
        redisUtils.zAdd("z", "m", 1.5d);
        redisUtils.zRemove("z", "m");
        redisUtils.zRange("z", 0, -1);
        redisUtils.zRangeByScore("z", 0, 10);
        redisUtils.zIncrementScore("z", "m", 1.0d);
        redisUtils.zScore("z", "m");
        redisUtils.zSize("z");
        redisUtils.zCount("z", 0, 10);

        verify(listOps).leftPush("l", "v");
        verify(listOps).leftPushAll("l", "a", "b");
        verify(listOps).rightPush("l", "v");
        verify(listOps).rightPushAll("l", "a", "b");
        verify(listOps).range("l", 0, -1);
        verify(listOps).leftPop("l");
        verify(listOps).rightPop("l");
        verify(listOps).size("l");
        verify(listOps).remove("l", 1, "v");
        verify(setOps).add("s", "a", "b");
        verify(setOps).remove("s", (Object) "a");
        verify(setOps).members("s");
        verify(setOps).isMember("s", "a");
        verify(setOps).size("s");
        verify(zSetOps).add("z", "m", 1.5d);
        verify(zSetOps).remove("z", (Object) "m");
        verify(zSetOps).range("z", 0, -1);
        verify(zSetOps).rangeByScore("z", 0, 10);
        verify(zSetOps).incrementScore("z", "m", 1.0d);
        verify(zSetOps).score("z", "m");
        verify(zSetOps).size("z");
        verify(zSetOps).count("z", 0, 10);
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
