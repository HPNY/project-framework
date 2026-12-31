package com.hpny.framework.redis;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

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
