package com.hpny.framework.core.util;

import java.lang.annotation.Annotation;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 按字段注解收集属性路径与值，支持嵌套 Bean、集合、Map 与数组。
 *
 * <p>典型场景：审计 diff、动态查询、脱敏前的敏感字段定位。路径格式：根对象字段为
 * {@code field}，嵌套 Bean 为 {@code parent.child}，集合/数组为 {@code items[0]}，
 * Map 为 {@code map[key]}。</p>
 *
 * <p>只扫描声明在字段上的注解（不支持方法注解或元注解）；跳过 static / synthetic 字段；
 * 通过对象身份去重，循环引用与共享引用只展开一次；{@code null} 字段会被保留（值为 null）。
 * 深度上限 32 层。JDK 类型不会被反射展开。</p>
 */
public final class AnnotatedFieldUtils {

    private static final int MAX_DEPTH = 32;

    private AnnotatedFieldUtils() {
    }

    /**
     * 扫描对象图中带指定注解的字段。
     *
     * @param root           根对象，{@code null} 时返回空 Map
     * @param annotationType 目标注解类型，不能为 {@code null}
     * @return 按扫描顺序排列的「路径 → 字段值」，值为 {@code null} 的字段也会保留
     * @throws NullPointerException annotationType 为 {@code null}
     */
    public static <A extends Annotation> Map<String, Object> scan(Object root, Class<A> annotationType) {
        Objects.requireNonNull(annotationType, "annotationType 不能为 null");
        Map<String, Object> result = new LinkedHashMap<>();
        if (root == null) {
            return result;
        }
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        traverse(root, "", annotationType, result, visited, 0);
        return Collections.unmodifiableMap(result);
    }

    private static <A extends Annotation> void traverse(Object node, String path, Class<A> annotationType,
                                                        Map<String, Object> result, Set<Object> visited, int depth) {
        if (node == null || depth > MAX_DEPTH || !visited.add(node)) {
            return;
        }
        if (node instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                traverse(entry.getValue(), path + "[" + entry.getKey() + "]", annotationType, result,
                        visited, depth + 1);
            }
            return;
        }
        if (node instanceof Iterable<?> iterable) {
            int index = 0;
            for (Object item : iterable) {
                traverse(item, path + "[" + index + "]", annotationType, result, visited, depth + 1);
                index++;
            }
            return;
        }
        if (node.getClass().isArray()) {
            int length = Array.getLength(node);
            for (int i = 0; i < length; i++) {
                traverse(Array.get(node, i), path + "[" + i + "]", annotationType, result, visited, depth + 1);
            }
            return;
        }
        if (!BeanFieldSupport.isTraversableBean(node.getClass())) {
            return;
        }
        for (Field field : BeanFieldSupport.fieldsOf(node.getClass())) {
            Object value = BeanFieldSupport.read(field, node);
            String fieldPath = path.isEmpty() ? field.getName() : path + "." + field.getName();
            if (field.isAnnotationPresent(annotationType)) {
                result.put(fieldPath, value);
            }
            traverse(value, fieldPath, annotationType, result, visited, depth + 1);
        }
    }
}
