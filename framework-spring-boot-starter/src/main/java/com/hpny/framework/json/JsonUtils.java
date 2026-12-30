package com.hpny.framework.json;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Objects;

/**
 * 统一入口的 JSON 序列化工具。
 *
 * <p><b>为什么不让业务自己 {@code new ObjectMapper()}</b>：日期格式、空值处理、循环引用策略、
 * 未知字段容忍度都会因此各不相同，同一段代码在不同模块的表现会不一致；更隐蔽的是缓存场景——
 * 写入与读取用了不同配置的 mapper，会出现"能写进去但读不出来"的诡异问题。</p>
 *
 * <p>本类由 Spring 注入容器里唯一的 {@link ObjectMapper} 构造，因此与 {@link
 * com.hpny.framework.redis.RedisUtils} 使用<b>完全相同的配置</b>：两者拿到的都是同一个实例。</p>
 *
 * <p>null 语义：{@link #toJson(Object)} 对 {@code null} 返回 {@code null}（而不是字符串
 * {@code "null"}），{@link #fromJson(String, Class)} 对 {@code null} 也返回 {@code null}，
 * 便于与"缓存未命中返回 null"的约定直接衔接。</p>
 */
public class JsonUtils {

    private final ObjectMapper objectMapper;

    /**
     * @param objectMapper Spring 容器中的 {@link ObjectMapper}，不能为 {@code null}
     */
    public JsonUtils(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper 不能为 null");
    }

    /**
     * 暴露底层 mapper，供需要特殊序列化配置的场景使用。
     *
     * @return 容器中的 {@link ObjectMapper}
     */
    public ObjectMapper getObjectMapper() {
        return objectMapper;
    }

    /**
     * 把对象序列化为 JSON 文本。
     *
     * @param value 待序列化对象，可为 {@code null}
     * @return JSON 文本；入参为 {@code null} 时返回 {@code null}
     * @throws IllegalStateException 序列化失败（循环引用、getter 抛异常等）
     */
    public String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("JSON 序列化失败: " + value.getClass().getName(), ex);
        }
    }

    /**
     * 把 JSON 文本反序列化为对象。
     *
     * @param json JSON 文本，可为 {@code null}
     * @param type 目标类型，不能为 {@code null}
     * @param <T>  目标类型
     * @return 反序列化结果；入参为 {@code null} 时返回 {@code null}
     * @throws IllegalStateException 反序列化失败（格式错误、字段类型不匹配等）
     */
    public <T> T fromJson(String json, Class<T> type) {
        Objects.requireNonNull(type, "type 不能为 null");
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("JSON 反序列化失败: " + type.getName(), ex);
        }
    }

    /**
     * 把 JSON 数组文本反序列化为列表。
     *
     * @param json        JSON 数组文本，可为 {@code null}
     * @param elementType 元素类型，不能为 {@code null}
     * @param <T>         元素类型
     * @return 列表；入参为 {@code null} 时返回 {@code null}
     * @throws IllegalStateException 反序列化失败
     */
    public <T> List<T> fromJsonToList(String json, Class<T> elementType) {
        Objects.requireNonNull(elementType, "elementType 不能为 null");
        if (json == null) {
            return null;
        }
        try {
            JavaType listType = objectMapper.getTypeFactory()
                    .constructCollectionType(List.class, elementType);
            return objectMapper.readValue(json, listType);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("JSON 列表反序列化失败: " + elementType.getName(), ex);
        }
    }

    /**
     * 在已有对象与目标类型之间转换（无需经过字符串）。
     *
     * @param source 源对象，可为 {@code null}
     * @param type   目标类型，不能为 {@code null}
     * @param <T>    目标类型
     * @return 转换结果；入参为 {@code null} 时返回 {@code null}
     * @throws IllegalStateException 转换失败（字段无法映射等）
     */
    public <T> T convert(Object source, Class<T> type) {
        Objects.requireNonNull(type, "type 不能为 null");
        if (source == null) {
            return null;
        }
        try {
            return objectMapper.convertValue(source, type);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("对象转换为 " + type.getName() + " 失败", ex);
        }
    }
}
