package com.hpny.framework.redis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 基于 {@link StringRedisTemplate} 的精简 Redis 工具。
 *
 * <p>来源：四个工作区中高度重复的 1400 余行 {@code RedisUtils}。新实现保留高频能力：
 * key 过期、字符串、Hash、List、Set、ZSet 与 JSON 对象读写；移除容易误用或造成阻塞的
 * {@code keys(pattern)}、非原子的“自增并设置过期”等接口。需要高级命令时可通过
 * {@link #getTemplate()} 使用原生模板。</p>
 *
 * <p>对象序列化使用统一注入的 Jackson {@link ObjectMapper}，不再依赖 fastjson2。</p>
 */
public class RedisUtils {

    private final StringRedisTemplate template;
    private final ObjectMapper objectMapper;

    public RedisUtils(StringRedisTemplate template, ObjectMapper objectMapper) {
        this.template = Objects.requireNonNull(template, "template 不能为 null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper 不能为 null");
    }

    public StringRedisTemplate getTemplate() {
        return template;
    }

    /** -------------------- key -------------------- */

    public Boolean delete(String key) {
        return template.delete(key);
    }

    public Long delete(Collection<String> keys) {
        return template.delete(keys);
    }

    public Boolean hasKey(String key) {
        return template.hasKey(key);
    }

    public Boolean expire(String key, long timeout, TimeUnit unit) {
        return template.expire(key, timeout, unit);
    }

    public Long getExpire(String key, TimeUnit unit) {
        return template.getExpire(key, unit);
    }

    /** -------------------- string -------------------- */

    public void set(String key, String value) {
        template.opsForValue().set(key, value);
    }

    public void set(String key, String value, long timeout, TimeUnit unit) {
        template.opsForValue().set(key, value, timeout, unit);
    }

    public Boolean setIfAbsent(String key, String value) {
        return template.opsForValue().setIfAbsent(key, value);
    }

    public Boolean setIfAbsent(String key, String value, long timeout, TimeUnit unit) {
        return template.opsForValue().setIfAbsent(key, value, timeout, unit);
    }

    public String get(String key) {
        return template.opsForValue().get(key);
    }

    public List<String> multiGet(Collection<String> keys) {
        return template.opsForValue().multiGet(keys);
    }

    public void multiSet(Map<String, String> values) {
        template.opsForValue().multiSet(values);
    }

    public Boolean multiSetIfAbsent(Map<String, String> values) {
        return template.opsForValue().multiSetIfAbsent(values);
    }

    public Long increment(String key, long delta) {
        return template.opsForValue().increment(key, delta);
    }

    public Double increment(String key, double delta) {
        return template.opsForValue().increment(key, delta);
    }

    /** -------------------- hash -------------------- */

    public Object hGet(String key, String field) {
        return template.opsForHash().get(key, field);
    }

    public Map<Object, Object> hGetAll(String key) {
        return template.opsForHash().entries(key);
    }

    public void hPut(String key, String field, String value) {
        template.opsForHash().put(key, field, value);
    }

    public void hPutAll(String key, Map<String, String> values) {
        template.opsForHash().putAll(key, values);
    }

    public Long hDelete(String key, Object... fields) {
        return template.opsForHash().delete(key, fields);
    }

    public Boolean hExists(String key, String field) {
        return template.opsForHash().hasKey(key, field);
    }

    public Long hIncrement(String key, String field, long delta) {
        return template.opsForHash().increment(key, field, delta);
    }

    public Set<Object> hKeys(String key) {
        return template.opsForHash().keys(key);
    }

    /** -------------------- list -------------------- */

    public Long lLeftPush(String key, String value) {
        return template.opsForList().leftPush(key, value);
    }

    public Long lLeftPushAll(String key, String... values) {
        return template.opsForList().leftPushAll(key, values);
    }

    public Long lRightPush(String key, String value) {
        return template.opsForList().rightPush(key, value);
    }

    public Long lRightPushAll(String key, String... values) {
        return template.opsForList().rightPushAll(key, values);
    }

    public List<String> lRange(String key, long start, long end) {
        return template.opsForList().range(key, start, end);
    }

    public String lLeftPop(String key) {
        return template.opsForList().leftPop(key);
    }

    public String lRightPop(String key) {
        return template.opsForList().rightPop(key);
    }

    public Long lLen(String key) {
        return template.opsForList().size(key);
    }

    public Long lRemove(String key, long count, String value) {
        return template.opsForList().remove(key, count, value);
    }

    /** -------------------- set -------------------- */

    public Long sAdd(String key, String... values) {
        return template.opsForSet().add(key, values);
    }

    public Long sRemove(String key, Object... values) {
        return template.opsForSet().remove(key, values);
    }

    public Set<String> sMembers(String key) {
        return template.opsForSet().members(key);
    }

    public Boolean sIsMember(String key, Object value) {
        return template.opsForSet().isMember(key, value);
    }

    public Long sSize(String key) {
        return template.opsForSet().size(key);
    }

    /** -------------------- sorted set -------------------- */

    public Boolean zAdd(String key, String value, double score) {
        return template.opsForZSet().add(key, value, score);
    }

    public Long zRemove(String key, Object... values) {
        return template.opsForZSet().remove(key, values);
    }

    public Set<String> zRange(String key, long start, long end) {
        return template.opsForZSet().range(key, start, end);
    }

    public Set<String> zRangeByScore(String key, double min, double max) {
        return template.opsForZSet().rangeByScore(key, min, max);
    }

    public Double zIncrementScore(String key, String value, double delta) {
        return template.opsForZSet().incrementScore(key, value, delta);
    }

    public Double zScore(String key, String value) {
        return template.opsForZSet().score(key, value);
    }

    public Long zSize(String key) {
        return template.opsForZSet().size(key);
    }

    public Long zCount(String key, double min, double max) {
        return template.opsForZSet().count(key, min, max);
    }

    /** -------------------- JSON object -------------------- */

    public void setObject(String key, Object value) {
        set(key, writeJson(value));
    }

    public void setObject(String key, Object value, long timeout, TimeUnit unit) {
        set(key, writeJson(value), timeout, unit);
    }

    public <T> T getObject(String key, Class<T> type) {
        Objects.requireNonNull(type, "type 不能为 null");
        String json = get(key);
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Redis JSON 反序列化失败, key=" + key, ex);
        }
    }

    public <T> List<T> getList(String key, Class<T> elementType) {
        Objects.requireNonNull(elementType, "elementType 不能为 null");
        String json = get(key);
        if (json == null) {
            return null;
        }
        try {
            JavaType listType = objectMapper.getTypeFactory()
                    .constructCollectionType(List.class, elementType);
            return objectMapper.readValue(json, listType);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Redis JSON 列表反序列化失败, key=" + key, ex);
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Redis JSON 序列化失败", ex);
        }
    }
}
