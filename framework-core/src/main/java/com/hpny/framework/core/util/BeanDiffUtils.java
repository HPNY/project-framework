package com.hpny.framework.core.util;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 深度属性比较，用于「变更前后差异」报表。
 *
 * <p>支持嵌套 Bean、List、Set、Map 与数组：Bean 按字段递归比较；List/数组按索引比较并额外报告
 * {@code .size} / {@code .length}；Map 按键的并集比较；Set 按集合相等性整体比较。
 * 结果路径以 {@code $} 表示根，例如 {@code $.customer.name}、{@code $.items[0].price}、
 * {@code $.attrs[role]}。类型不匹配、null 与非 null 的差异会作为一条 {@link Difference} 返回，
 * 不会抛异常；循环引用按对象身份对去重，不会无限递归。</p>
 */
public final class BeanDiffUtils {

    private static final int MAX_DEPTH = 32;
    private static final String ROOT_PATH = "$";

    private BeanDiffUtils() {
    }

    /**
     * 一条属性差异。
     *
     * @param path   属性路径（以 {@code $} 开头）
     * @param before 变更前的值
     * @param after  变更后的值
     */
    public record Difference(String path, Object before, Object after) {
    }

    /**
     * 比较两个对象图，返回所有差异；两个参数都为 {@code null} 或深度相等时返回空列表。
     *
     * @param before 变更前对象，可为 {@code null}
     * @param after  变更后对象，可为 {@code null}
     * @return 不可变的差异列表，按遍历顺序排列
     */
    public static List<Difference> diff(Object before, Object after) {
        List<Difference> differences = new ArrayList<>();
        VisitedPairs visited = new VisitedPairs();
        compare(before, after, ROOT_PATH, visited, differences, 0);
        return Collections.unmodifiableList(differences);
    }

    private static void compare(Object before, Object after, String path, VisitedPairs visited,
                                List<Difference> differences, int depth) {
        if (before == after) {
            return;
        }
        if (before == null || after == null || depth > MAX_DEPTH) {
            differences.add(new Difference(path, before, after));
            return;
        }
        if (before.getClass() != after.getClass()) {
            differences.add(new Difference(path, before, after));
            return;
        }
        if (before instanceof Map<?, ?> left && after instanceof Map<?, ?> right) {
            if (!visited.mark(before, after)) {
                return;
            }
            compareMaps(left, right, path, visited, differences, depth);
            return;
        }
        if (before instanceof Collection<?> left && after instanceof Collection<?> right) {
            if (left instanceof Set<?> || right instanceof Set<?>) {
                if (!Objects.equals(left, right)) {
                    differences.add(new Difference(path, left, right));
                }
                return;
            }
            if (!visited.mark(before, after)) {
                return;
            }
            compareCollections(left, right, path, visited, differences, depth);
            return;
        }
        if (before.getClass().isArray()) {
            if (!visited.mark(before, after)) {
                return;
            }
            compareArrays(before, after, path, visited, differences, depth);
            return;
        }
        if (BeanFieldSupport.isSimpleType(before.getClass())) {
            if (!before.equals(after)) {
                differences.add(new Difference(path, before, after));
            }
            return;
        }
        if (!BeanFieldSupport.isTraversableBean(before.getClass())) {
            if (!before.equals(after)) {
                differences.add(new Difference(path, before, after));
            }
            return;
        }
        if (!visited.mark(before, after)) {
            return;
        }
        for (Field field : BeanFieldSupport.fieldsOf(before.getClass())) {
            Object leftValue = BeanFieldSupport.read(field, before);
            Object rightValue = BeanFieldSupport.read(field, after);
            compare(leftValue, rightValue, path + "." + field.getName(), visited, differences, depth + 1);
        }
    }

    private static void compareMaps(Map<?, ?> left, Map<?, ?> right, String path, VisitedPairs visited,
                                    List<Difference> differences, int depth) {
        Set<Object> keys = new LinkedHashSet<>();
        keys.addAll(left.keySet());
        keys.addAll(right.keySet());
        for (Object key : keys) {
            String childPath = path + "[" + key + "]";
            boolean inLeft = left.containsKey(key);
            boolean inRight = right.containsKey(key);
            if (inLeft && inRight) {
                compare(left.get(key), right.get(key), childPath, visited, differences, depth + 1);
            } else if (inLeft) {
                differences.add(new Difference(childPath, left.get(key), null));
            } else {
                differences.add(new Difference(childPath, null, right.get(key)));
            }
        }
    }

    private static void compareCollections(Collection<?> left, Collection<?> right, String path, VisitedPairs visited,
                                           List<Difference> differences, int depth) {
        Object[] leftItems = left.toArray();
        Object[] rightItems = right.toArray();
        if (leftItems.length != rightItems.length) {
            differences.add(new Difference(path + ".size", leftItems.length, rightItems.length));
        }
        int common = Math.min(leftItems.length, rightItems.length);
        for (int i = 0; i < common; i++) {
            compare(leftItems[i], rightItems[i], path + "[" + i + "]", visited, differences, depth + 1);
        }
        for (int i = common; i < leftItems.length; i++) {
            differences.add(new Difference(path + "[" + i + "]", leftItems[i], null));
        }
        for (int i = common; i < rightItems.length; i++) {
            differences.add(new Difference(path + "[" + i + "]", null, rightItems[i]));
        }
    }

    private static void compareArrays(Object left, Object right, String path, VisitedPairs visited,
                                      List<Difference> differences, int depth) {
        int leftLength = Array.getLength(left);
        int rightLength = Array.getLength(right);
        if (leftLength != rightLength) {
            differences.add(new Difference(path + ".length", leftLength, rightLength));
        }
        int common = Math.min(leftLength, rightLength);
        for (int i = 0; i < common; i++) {
            compare(Array.get(left, i), Array.get(right, i), path + "[" + i + "]", visited, differences, depth + 1);
        }
        for (int i = common; i < leftLength; i++) {
            differences.add(new Difference(path + "[" + i + "]", Array.get(left, i), null));
        }
        for (int i = common; i < rightLength; i++) {
            differences.add(new Difference(path + "[" + i + "]", null, Array.get(right, i)));
        }
    }

    /** 按对象身份记录已比较的 (before, after) 对，防止循环引用导致无限递归。 */
    private static final class VisitedPairs {
        private final Map<Object, Set<Object>> pairs = new IdentityHashMap<>();

        boolean mark(Object left, Object right) {
            Set<Object> rights = pairs.get(left);
            if (rights == null) {
                rights = Collections.newSetFromMap(new IdentityHashMap<>());
                pairs.put(left, rights);
            }
            return rights.add(right);
        }
    }
}
