package com.hpny.framework.lock;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 根据 {@link RequestKeyParam} 构造 {@link RequestLock} 的 Redis key。
 *
 * <p>key 形如 {@code prefix:v2:SimpleClassName.method:sha256hex}。参与锁维度的名称与值先按
 * 稳定规则编码：Map 按键排序、Set 元素排序、List/数组保持顺序、对象字段按名称排序，
 * 所有变长内容使用长度前缀，再整体计算 SHA-256。这样既不依赖 Map/Set 的遍历顺序或对象默认
 * {@code toString} 的身份哈希，也不在 Redis key 中暴露原始参数值。</p>
 *
 * <p>优先使用直接标注在方法参数上的注解；若没有，则递归扫描参数对象/集合/Map/数组
 * 中标注了 {@link RequestKeyParam} 的字段。对象、集合、Map 与数组都登记到 visited，
 * 且容器嵌套同样计入 {@link #MAX_DEPTH}，因此自引用容器与深层嵌套容器只会提前截断，
 * 不会无限递归；JDK / Jakarta / Spring 类型不会被反射展开。</p>
 */
public final class RequestLockKeyGenerator {

    private static final int MAX_DEPTH = 5;
    private static final int SORT_MAX_DEPTH = MAX_DEPTH * 2;
    private static final String KEY_VERSION = "v2";
    private static final String HASH_ALGORITHM = "SHA-256";
    private static final Object UNREADABLE = new Object();

    private RequestLockKeyGenerator() {
    }

    public static String generateKey(ProceedingJoinPoint joinPoint, RequestLock requestLock) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        // JDK 动态代理（proxy-target-class=false）下 signature.getMethod() 是接口方法，
        // 直接读它拿不到实现类方法参数上的 @RequestKeyParam，会误报“未标注任何 @RequestKeyParam”。
        Method method = resolveTargetMethod(joinPoint, signature);
        Object[] args = joinPoint.getArgs();
        Parameter[] parameters = method.getParameters();
        List<KeyPart> parts = new ArrayList<>();

        for (int i = 0; i < parameters.length && i < args.length; i++) {
            RequestKeyParam annotation = parameters[i].getAnnotation(RequestKeyParam.class);
            if (annotation != null) {
                String name = StringUtils.hasText(annotation.value())
                        ? annotation.value() : parameters[i].getName();
                parts.add(new KeyPart(name, encodeValue(args[i], newIdentitySet(), 0, MAX_DEPTH)));
            }
        }

        if (parts.isEmpty()) {
            Set<Object> visited = newIdentitySet();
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
        return requestLock.prefix() + ":" + KEY_VERSION + ":" + target + ":" + sha256Hex(encodeParts(parts));
    }

    private static Method resolveTargetMethod(ProceedingJoinPoint joinPoint, MethodSignature signature) {
        Method method = signature.getMethod();
        Object target = joinPoint.getTarget();
        if (target == null) {
            return method;
        }
        try {
            return AopUtils.getMostSpecificMethod(method, AopUtils.getTargetClass(target));
        } catch (RuntimeException ex) {
            return method;
        }
    }

    private static String encodeParts(List<KeyPart> parts) {
        StringBuilder out = new StringBuilder();
        out.append(parts.size()).append(':');
        for (KeyPart part : parts) {
            appendPrefixed(out, part.name());
            appendPrefixed(out, part.encodedValue());
        }
        return out.toString();
    }

    private static void collect(Object value, List<KeyPart> parts, int depth, Set<Object> visited) {
        if (value == null || depth > MAX_DEPTH) {
            return;
        }
        Class<?> type = value.getClass();
        // 容器必须和对象一样登记到 visited，并且下沉 depth：
        // 只登记对象的话，自引用容器（list 包含自己）与深层嵌套容器会无限递归。
        if (value instanceof Collection<?> collection) {
            if (!visited.add(value)) {
                return;
            }
            for (Object item : orderedCollectionItems(collection)) {
                collect(item, parts, depth + 1, visited);
            }
            return;
        }
        if (value instanceof Map<?, ?> map) {
            if (!visited.add(value)) {
                return;
            }
            for (Object item : orderedMapValues(map)) {
                collect(item, parts, depth + 1, visited);
            }
            return;
        }
        if (type.isArray()) {
            if (!visited.add(value)) {
                return;
            }
            int length = Array.getLength(value);
            for (int i = 0; i < length; i++) {
                collect(Array.get(value, i), parts, depth + 1, visited);
            }
            return;
        }
        if (isSimpleType(type)) {
            return;
        }
        if (!visited.add(value)) {
            return;
        }
        for (Field field : sortedFields(type)) {
            RequestKeyParam annotation = field.getAnnotation(RequestKeyParam.class);
            if (annotation == null && isSimpleType(field.getType())) {
                continue;
            }
            Object fieldValue = readField(field, value);
            if (fieldValue == UNREADABLE) {
                continue;
            }
            if (annotation != null) {
                String name = StringUtils.hasText(annotation.value())
                        ? annotation.value() : field.getName();
                parts.add(new KeyPart(name, encodeValue(fieldValue, newIdentitySet(), 0, MAX_DEPTH)));
            } else {
                collect(fieldValue, parts, depth + 1, visited);
            }
        }
    }

    private static List<Object> orderedCollectionItems(Collection<?> collection) {
        List<Object> items = new ArrayList<>(collection);
        if (collection instanceof Set<?>) {
            Map<Object, String> encodings = new IdentityHashMap<>();
            for (Object item : items) {
                encodings.put(item, encodeValue(item, newIdentitySet(), 0, SORT_MAX_DEPTH));
            }
            items.sort((left, right) -> encodings.get(left).compareTo(encodings.get(right)));
        }
        return items;
    }

    private static List<Object> orderedMapValues(Map<?, ?> map) {
        List<EncodedEntry> entries = new ArrayList<>(map.size());
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String encodedKey = encodeValue(entry.getKey(), newIdentitySet(), 0, SORT_MAX_DEPTH);
            String encodedValue = encodeValue(entry.getValue(), newIdentitySet(), 0, SORT_MAX_DEPTH);
            entries.add(new EncodedEntry(encodedKey, encodedValue, entry.getValue()));
        }
        entries.sort((left, right) -> {
            int byKey = left.encodedKey().compareTo(right.encodedKey());
            return byKey != 0 ? byKey : left.encodedValue().compareTo(right.encodedValue());
        });
        List<Object> values = new ArrayList<>(entries.size());
        for (EncodedEntry entry : entries) {
            values.add(entry.rawValue());
        }
        return values;
    }

    private static List<Field> sortedFields(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> current = type; current != null && current != Object.class;
             current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                if (Modifier.isStatic(modifiers) || Modifier.isTransient(modifiers) || field.isSynthetic()) {
                    continue;
                }
                fields.add(field);
            }
        }
        fields.sort(Comparator.comparing((Field field) -> field.getName())
                .thenComparing(field -> field.getDeclaringClass().getName()));
        return fields;
    }

    private static Object readField(Field field, Object owner) {
        try {
            field.setAccessible(true);
            return field.get(owner);
        } catch (IllegalAccessException | RuntimeException ex) {
            return UNREADABLE;
        }
    }

    private static Set<Object> newIdentitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
    }

    private static String encodeValue(Object value, Set<Object> visiting, int depth, int maxDepth) {
        if (value == null) {
            return "null";
        }
        if (depth > maxDepth) {
            return "truncated";
        }
        if (value instanceof Boolean bool) {
            return bool ? "bool:1" : "bool:0";
        }
        if (value instanceof Character character) {
            return "char:" + (int) character.charValue();
        }
        if (value instanceof Number number) {
            StringBuilder out = new StringBuilder("num:");
            appendPrefixed(out, number.getClass().getName());
            appendPrefixed(out, number.toString());
            return out.toString();
        }
        if (value instanceof CharSequence text) {
            StringBuilder out = new StringBuilder("str:");
            appendPrefixed(out, text.toString());
            return out.toString();
        }
        if (value instanceof Enum<?> enumValue) {
            StringBuilder out = new StringBuilder("enum:");
            appendPrefixed(out, enumValue.getDeclaringClass().getName());
            appendPrefixed(out, enumValue.name());
            return out.toString();
        }
        if (value instanceof Map<?, ?> map) {
            return encodeMap(map, visiting, depth, maxDepth);
        }
        if (value instanceof Set<?> set) {
            return encodeSet(set, visiting, depth, maxDepth);
        }
        if (value instanceof Collection<?> collection) {
            if (!visiting.add(value)) {
                return "cycle";
            }
            try {
                StringBuilder out = new StringBuilder("list:").append(collection.size()).append(':');
                for (Object item : collection) {
                    appendPrefixed(out, encodeValue(item, visiting, depth + 1, maxDepth));
                }
                return out.toString();
            } finally {
                visiting.remove(value);
            }
        }
        Class<?> type = value.getClass();
        if (type.isArray()) {
            if (!visiting.add(value)) {
                return "cycle";
            }
            try {
                int length = Array.getLength(value);
                StringBuilder out = new StringBuilder("array:").append(length).append(':');
                for (int i = 0; i < length; i++) {
                    appendPrefixed(out, encodeValue(Array.get(value, i), visiting, depth + 1, maxDepth));
                }
                return out.toString();
            } finally {
                visiting.remove(value);
            }
        }
        if (isSimpleType(type)) {
            StringBuilder out = new StringBuilder("val:");
            appendPrefixed(out, type.getName());
            appendPrefixed(out, String.valueOf(value));
            return out.toString();
        }
        return encodeObject(value, type, visiting, depth, maxDepth);
    }

    private static String encodeMap(Map<?, ?> map, Set<Object> visiting, int depth, int maxDepth) {
        if (!visiting.add(map)) {
            return "cycle";
        }
        try {
            List<EncodedEntry> entries = new ArrayList<>(map.size());
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String encodedKey = encodeValue(entry.getKey(), visiting, depth + 1, maxDepth);
                String encodedValue = encodeValue(entry.getValue(), visiting, depth + 1, maxDepth);
                entries.add(new EncodedEntry(encodedKey, encodedValue, null));
            }
            entries.sort((left, right) -> {
                int byKey = left.encodedKey().compareTo(right.encodedKey());
                return byKey != 0 ? byKey : left.encodedValue().compareTo(right.encodedValue());
            });
            StringBuilder out = new StringBuilder("map:").append(entries.size()).append(':');
            for (EncodedEntry entry : entries) {
                appendPrefixed(out, entry.encodedKey());
                appendPrefixed(out, entry.encodedValue());
            }
            return out.toString();
        } finally {
            visiting.remove(map);
        }
    }

    private static String encodeSet(Set<?> set, Set<Object> visiting, int depth, int maxDepth) {
        if (!visiting.add(set)) {
            return "cycle";
        }
        try {
            List<String> encoded = new ArrayList<>(set.size());
            for (Object item : set) {
                encoded.add(encodeValue(item, visiting, depth + 1, maxDepth));
            }
            encoded.sort(Comparator.naturalOrder());
            StringBuilder out = new StringBuilder("set:").append(encoded.size()).append(':');
            for (String item : encoded) {
                appendPrefixed(out, item);
            }
            return out.toString();
        } finally {
            visiting.remove(set);
        }
    }

    private static String encodeObject(Object value, Class<?> type, Set<Object> visiting, int depth,
                                        int maxDepth) {
        if (!visiting.add(value)) {
            return "cycle";
        }
        try {
            List<Field> fields = sortedFields(type);
            StringBuilder out = new StringBuilder("obj:");
            appendPrefixed(out, type.getName());
            out.append(fields.size()).append(':');
            for (Field field : fields) {
                appendPrefixed(out, field.getName());
                Object fieldValue = readField(field, value);
                appendPrefixed(out, fieldValue == UNREADABLE
                        ? "unreadable"
                        : encodeValue(fieldValue, visiting, depth + 1, maxDepth));
            }
            return out.toString();
        } finally {
            visiting.remove(value);
        }
    }

    private static void appendPrefixed(StringBuilder out, String value) {
        out.append(value.length()).append(':').append(value);
    }

    private static String sha256Hex(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
            byte[] hash = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("当前 JVM 不支持 " + HASH_ALGORITHM, ex);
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

    private record KeyPart(String name, String encodedValue) {
    }

    private record EncodedEntry(String encodedKey, String encodedValue, Object rawValue) {
    }
}
