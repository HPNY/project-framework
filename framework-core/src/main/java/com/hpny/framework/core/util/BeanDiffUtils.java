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
 * {@code .size} / {@code .length}；Map 按键的并集比较；Set 按集合相等性整体比较。Map 与 Collection
 * 按结构语义比较，不因具体实现类不同（如 HashMap 与 LinkedHashMap、ArrayList 与 LinkedList）
 * 而把整个容器误报为类型差异；数组仍要求数组类型一致。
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
        if (before == null || after == null) {
            differences.add(new Difference(path, before, after));
            return;
        }
        if (depth > MAX_DEPTH) {
            // 超出深度上限时用 equals 兜底，值相等不应被误报为差异
            if (!Objects.equals(before, after)) {
                differences.add(new Difference(path, before, after));
            }
            return;
        }
        boolean beforeMap = before instanceof Map<?, ?>;
        boolean afterMap = after instanceof Map<?, ?>;
        if (beforeMap || afterMap) {
            if (!beforeMap || !afterMap) {
                differences.add(new Difference(path, before, after));
                return;
            }
            Map<?, ?> left = (Map<?, ?>) before;
            Map<?, ?> right = (Map<?, ?>) after;
            if (!visited.enter(before, after)) {
                return;
            }
            try {
                compareMaps(left, right, path, visited, differences, depth);
            } finally {
                visited.leave(before, after);
            }
            return;
        }
        boolean beforeCollection = before instanceof Collection<?>;
        boolean afterCollection = after instanceof Collection<?>;
        if (beforeCollection || afterCollection) {
            if (!beforeCollection || !afterCollection) {
                differences.add(new Difference(path, before, after));
                return;
            }
            Collection<?> left = (Collection<?>) before;
            Collection<?> right = (Collection<?>) after;
            if (left instanceof Set<?> || right instanceof Set<?>) {
                if (!Objects.equals(left, right)) {
                    differences.add(new Difference(path, left, right));
                }
                return;
            }
            if (!visited.enter(before, after)) {
                return;
            }
            try {
                compareCollections(left, right, path, visited, differences, depth);
            } finally {
                visited.leave(before, after);
            }
            return;
        }
        boolean beforeArray = before.getClass().isArray();
        boolean afterArray = after.getClass().isArray();
        if (beforeArray || afterArray) {
            // 数组保留类型约束（如 int[] 与 long[] 属于类型不匹配），但不再被前置的 class 比较误伤
            if (!beforeArray || !afterArray || before.getClass() != after.getClass()) {
                differences.add(new Difference(path, before, after));
                return;
            }
            if (!visited.enter(before, after)) {
                return;
            }
            try {
                compareArrays(before, after, path, visited, differences, depth);
            } finally {
                visited.leave(before, after);
            }
            return;
        }
        if (before.getClass() != after.getClass()) {
            differences.add(new Difference(path, before, after));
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
        if (!visited.enter(before, after)) {
            return;
        }
        try {
            for (Field field : BeanFieldSupport.fieldsOf(before.getClass())) {
                Object leftValue = BeanFieldSupport.read(field, before);
                Object rightValue = BeanFieldSupport.read(field, after);
                compare(leftValue, rightValue, path + "." + field.getName(), visited, differences, depth + 1);
            }
        } finally {
            visited.leave(before, after);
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

    /**
     * 按对象身份记录“当前递归路径上”的 (before, after) 对，用于截断循环引用。
     *
     * <p>必须是<b>路径栈</b>而不是全局去重集合：若把共享引用当作已处理，同一对象被两个字段
     * 共享时，只有先遍历到的路径会展开，另一条路径的差异会被静默丢弃（审计报表缺项）。
     * 因此 enter 登记、finally 中 leave，离开当前路径即释放。</p>
     */
    private static final class VisitedPairs {
        private final Map<Object, Set<Object>> pairs = new IdentityHashMap<>();

        boolean enter(Object left, Object right) {
            Set<Object> rights = pairs.get(left);
            if (rights == null) {
                rights = Collections.newSetFromMap(new IdentityHashMap<>());
                pairs.put(left, rights);
            }
            return rights.add(right);
        }

        void leave(Object left, Object right) {
            Set<Object> rights = pairs.get(left);
            if (rights == null) {
                return;
            }
            rights.remove(right);
            if (rights.isEmpty()) {
                pairs.remove(left);
            }
        }
    }
}
