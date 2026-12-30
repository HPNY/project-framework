package com.hpny.framework.lock;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.util.StringUtils;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 根据 {@link RequestKeyParam} 构造 {@link RequestLock} 的 Redis key。
 *
 * <p>优先使用直接标注在方法参数上的注解；若没有，则递归扫描参数对象/集合/Map/数组
 * 中标注了 {@link RequestKeyParam} 的字段。对象、集合、Map 与数组都登记到 visited，
 * 且容器嵌套同样计入 {@link #MAX_DEPTH}，因此自引用容器与深层嵌套容器只会提前截断，
 * 不会无限递归；JDK / Jakarta / Spring 类型不会被反射展开。</p>
 */
public final class RequestLockKeyGenerator {

    private static final int MAX_DEPTH = 5;

    private RequestLockKeyGenerator() {
    }

    public static String generateKey(ProceedingJoinPoint joinPoint, RequestLock requestLock) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        Object[] args = joinPoint.getArgs();
        Parameter[] parameters = method.getParameters();
        List<String> parts = new ArrayList<>();

        for (int i = 0; i < parameters.length && i < args.length; i++) {
            RequestKeyParam annotation = parameters[i].getAnnotation(RequestKeyParam.class);
            if (annotation != null) {
                String name = StringUtils.hasText(annotation.value())
                        ? annotation.value() : parameters[i].getName();
                parts.add(name + "=" + valueToString(args[i]));
            }
        }

        if (parts.isEmpty()) {
            Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
            for (Object arg : args) {
                collect(arg, parts, 0, visited);
            }
        }

        if (parts.isEmpty()) {
            throw new IllegalArgumentException(String.format(
                    "方法 %s.%s 使用了 @RequestLock，但未标注任何 @RequestKeyParam",
                    method.getDeclaringClass().getSimpleName(), method.getName()));
        }

        String target = method.getDeclaringClass().getSimpleName() + "." + method.getName();
        return requestLock.prefix() + ":" + target + ":"
                + String.join(requestLock.delimiter(), parts);
    }

    private static void collect(Object value, List<String> parts, int depth, Set<Object> visited) {
        if (value == null || depth > MAX_DEPTH) {
            return;
        }
        // 容器必须和对象一样登记到 visited，并且下沉 depth：
        // 只登记对象的话，自引用容器（list 包含自己）与深层嵌套容器会无限递归。
        if (value instanceof Collection || value instanceof Map || value.getClass().isArray()) {
            if (!visited.add(value)) {
                return;
            }
            if (value instanceof Collection) {
                for (Object item : (Collection<?>) value) {
                    collect(item, parts, depth + 1, visited);
                }
            } else if (value instanceof Map) {
                for (Object item : ((Map<?, ?>) value).values()) {
                    collect(item, parts, depth + 1, visited);
                }
            } else {
                int length = Array.getLength(value);
                for (int i = 0; i < length; i++) {
                    collect(Array.get(value, i), parts, depth + 1, visited);
                }
            }
            return;
        }
        if (isSimpleType(value.getClass())) {
            return;
        }
        if (!visited.add(value)) {
            return;
        }
        Class<?> type = value.getClass();
        while (type != null && type != Object.class) {
            for (Field field : type.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                if (Modifier.isStatic(modifiers) || Modifier.isTransient(modifiers) || field.isSynthetic()) {
                    continue;
                }
                RequestKeyParam annotation = field.getAnnotation(RequestKeyParam.class);
                if (annotation == null && isSimpleType(field.getType())) {
                    continue;
                }
                field.setAccessible(true);
                Object fieldValue;
                try {
                    fieldValue = field.get(value);
                } catch (IllegalAccessException ex) {
                    continue;
                }
                if (annotation != null) {
                    String name = StringUtils.hasText(annotation.value())
                            ? annotation.value() : field.getName();
                    parts.add(name + "=" + valueToString(fieldValue));
                } else {
                    collect(fieldValue, parts, depth + 1, visited);
                }
            }
            type = type.getSuperclass();
        }
    }

    private static boolean isSimpleType(Class<?> type) {
        if (type.isPrimitive() || type.isEnum()) {
            return true;
        }
        String name = type.getName();
        return type == Boolean.class || Number.class.isAssignableFrom(type)
                || type == Character.class || CharSequence.class.isAssignableFrom(type)
                || name.startsWith("java.") || name.startsWith("javax.")
                || name.startsWith("jakarta.")
                || name.startsWith("org.springframework.");
    }

    private static String valueToString(Object value) {
        return value == null ? "null" : String.valueOf(value);
    }
}
