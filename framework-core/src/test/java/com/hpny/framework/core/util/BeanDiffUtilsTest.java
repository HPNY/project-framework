package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeanDiffUtilsTest {

    static class Address {
        String city;
        String zip;

        Address(String city, String zip) {
            this.city = city;
            this.zip = zip;
        }
    }

    static class User {
        String name;
        int age;
        Address address;
        List<String> tags;
        Map<String, String> attrs;
    }

    static class Node {
        String name;
        Node next;

        Node(String name) {
            this.name = name;
        }

        Node(String name, Node next) {
            this.name = name;
            this.next = next;
        }
    }

    @Test
    void detectsNestedBeanListAndMapChangesWithPaths() {
        User before = user("alice", 30, new Address("Beijing", "100"),
                Arrays.asList("a", "b"), mapOf("k1", "v1", "k2", "v2"));
        User after = user("alice", 31, new Address("Shanghai", "100"),
                Arrays.asList("a", "c", "d"), mapOf("k1", "v1", "k3", "v3"));

        List<BeanDiffUtils.Difference> differences = BeanDiffUtils.diff(before, after);
        Map<String, BeanDiffUtils.Difference> byPath = byPath(differences);

        assertEquals(7, differences.size(), String.valueOf(differences));
        assertEquals(new BeanDiffUtils.Difference("$.age", 30, 31), byPath.get("$.age"));
        assertEquals(new BeanDiffUtils.Difference("$.address.city", "Beijing", "Shanghai"),
                byPath.get("$.address.city"));
        assertEquals(new BeanDiffUtils.Difference("$.tags.size", 2, 3), byPath.get("$.tags.size"));
        assertEquals(new BeanDiffUtils.Difference("$.tags[1]", "b", "c"), byPath.get("$.tags[1]"));
        assertEquals(new BeanDiffUtils.Difference("$.tags[2]", null, "d"), byPath.get("$.tags[2]"));
        assertEquals(new BeanDiffUtils.Difference("$.attrs[k2]", "v2", null), byPath.get("$.attrs[k2]"));
        assertEquals(new BeanDiffUtils.Difference("$.attrs[k3]", null, "v3"), byPath.get("$.attrs[k3]"));
    }

    @Test
    void equalStructuresProduceNoDifferences() {
        User left = user("alice", 30, new Address("Beijing", "100"),
                Arrays.asList("a", "b"), mapOf("k1", "v1"));
        User right = user("alice", 30, new Address("Beijing", "100"),
                Arrays.asList("a", "b"), mapOf("k1", "v1"));

        assertTrue(BeanDiffUtils.diff(left, right).isEmpty());
        assertTrue(BeanDiffUtils.diff(null, null).isEmpty());
    }

    @Test
    void nullValuesAreReportedAsDifferences() {
        User before = user("alice", 30, null, Collections.emptyList(), new HashMap<>());
        User after = user("alice", 30, new Address("Beijing", "100"), Collections.emptyList(), new HashMap<>());

        Map<String, BeanDiffUtils.Difference> byPath = byPath(BeanDiffUtils.diff(before, after));

        assertEquals(1, byPath.size());
        assertEquals(new BeanDiffUtils.Difference("$.address", null, after.address), byPath.get("$.address"));

        List<BeanDiffUtils.Difference> rootDiff = BeanDiffUtils.diff(before, null);
        assertEquals(1, rootDiff.size());
        assertEquals("$", rootDiff.get(0).path());
        assertNull(rootDiff.get(0).after());
    }

    @Test
    void typeMismatchIsReportedAsSingleDifferenceInsteadOfThrowing() {
        List<BeanDiffUtils.Difference> differences = BeanDiffUtils.diff("1", 1);

        assertEquals(1, differences.size());
        assertEquals(new BeanDiffUtils.Difference("$", "1", 1), differences.get(0));

        User user = user("alice", 30, null, Collections.emptyList(), new HashMap<>());
        List<BeanDiffUtils.Difference> beanVsBean = BeanDiffUtils.diff(user, new Address("Beijing", "100"));
        assertEquals(Collections.singletonList(new BeanDiffUtils.Difference("$", user,
                new Address("Beijing", "100"))).size(), beanVsBean.size());
        assertEquals("$", beanVsBean.get(0).path());
    }

    @Test
    void cyclicGraphsTerminateAndStillReportChangedFields() {
        Node a1 = new Node("a");
        Node b1 = new Node("b");
        a1.next = b1;
        b1.next = a1;

        Node a2 = new Node("x");
        Node b2 = new Node("y");
        a2.next = b2;
        b2.next = a2;

        Map<String, BeanDiffUtils.Difference> byPath = byPath(BeanDiffUtils.diff(a1, a2));

        assertEquals(2, byPath.size());
        assertEquals(new BeanDiffUtils.Difference("$.name", "a", "x"), byPath.get("$.name"));
        assertEquals(new BeanDiffUtils.Difference("$.next.name", "b", "y"), byPath.get("$.next.name"));
    }

    @Test
    void setsAreComparedByEquality() {
        Set<String> left = new LinkedHashSet<>(Arrays.asList("a", "b"));
        Set<String> right = new LinkedHashSet<>(Arrays.asList("b", "a"));
        assertTrue(BeanDiffUtils.diff(left, right).isEmpty());

        List<BeanDiffUtils.Difference> differences = BeanDiffUtils.diff(left, Collections.singleton("c"));
        assertEquals(1, differences.size());
        assertEquals("$", differences.get(0).path());
    }

    @Test
    void comparesMapsAndListsStructurallyAcrossConcreteImplementations() {
        Map<String, String> hashMap = new HashMap<>();
        hashMap.put("a", "1");
        hashMap.put("b", "2");
        Map<String, String> linkedHashMap = new LinkedHashMap<>();
        linkedHashMap.put("b", "2");
        linkedHashMap.put("a", "1");

        assertTrue(BeanDiffUtils.diff(hashMap, linkedHashMap).isEmpty(),
                "Map 的具体实现和迭代顺序不应造成差异");

        List<String> arrayList = new ArrayList<>(Arrays.asList("x", "y"));
        List<String> linkedList = new LinkedList<>(Arrays.asList("x", "y"));
        assertTrue(BeanDiffUtils.diff(arrayList, linkedList).isEmpty(),
                "有序 List 的不同实现只要元素顺序一致就不应有差异");

        List<BeanDiffUtils.Difference> orderedDifferences = BeanDiffUtils.diff(
                arrayList, Arrays.asList("y", "x"));
        assertEquals(2, orderedDifferences.size());
        assertEquals(new BeanDiffUtils.Difference("$[0]", "x", "y"), orderedDifferences.get(0));
        assertEquals(new BeanDiffUtils.Difference("$[1]", "y", "x"), orderedDifferences.get(1));

        Set<String> hashSet = new HashSet<>(Arrays.asList("a", "b"));
        Set<String> treeSet = new TreeSet<>(Arrays.asList("b", "a"));
        assertTrue(BeanDiffUtils.diff(hashSet, treeSet).isEmpty(),
                "Set 的具体实现和迭代顺序不应造成差异");
    }

    @Test
    void differentContainerCategoriesAndArrayTypesRemainTypeMismatches() {
        List<BeanDiffUtils.Difference> mapVsList = BeanDiffUtils.diff(
                mapOf("a", "1"), Arrays.asList("a", "1"));
        assertEquals(1, mapVsList.size());
        assertEquals("$", mapVsList.get(0).path());

        List<BeanDiffUtils.Difference> setVsList = BeanDiffUtils.diff(
                new LinkedHashSet<>(Arrays.asList("a", "b")), Arrays.asList("a", "b"));
        assertEquals(1, setVsList.size());
        assertEquals("$", setVsList.get(0).path());

        List<BeanDiffUtils.Difference> listVsArray = BeanDiffUtils.diff(
                Arrays.asList("a"), new String[]{"a"});
        assertEquals(1, listVsArray.size());
        assertEquals("$", listVsArray.get(0).path());

        List<BeanDiffUtils.Difference> differentArrays = BeanDiffUtils.diff(
                new int[]{1, 2}, new long[]{1L, 2L});
        assertEquals(1, differentArrays.size());
        assertEquals("$", differentArrays.get(0).path());
    }

    @Test
    void reportsListShrinkAndArrayLengthChanges() {
        List<BeanDiffUtils.Difference> shrink = BeanDiffUtils.diff(
                Arrays.asList("a", "b", "c"), Arrays.asList("a"));
        Map<String, BeanDiffUtils.Difference> shrinkByPath = byPath(shrink);
        assertEquals(3, shrink.size(), String.valueOf(shrink));
        assertEquals(new BeanDiffUtils.Difference("$.size", 3, 1), shrinkByPath.get("$.size"));
        assertEquals(new BeanDiffUtils.Difference("$[1]", "b", null), shrinkByPath.get("$[1]"));
        assertEquals(new BeanDiffUtils.Difference("$[2]", "c", null), shrinkByPath.get("$[2]"));

        int[] leftArray = {1, 2, 3};
        int[] rightArray = {1, 9};
        Map<String, BeanDiffUtils.Difference> arrayByPath = byPath(BeanDiffUtils.diff(leftArray, rightArray));
        assertEquals(3, arrayByPath.size(), String.valueOf(arrayByPath));
        assertEquals(new BeanDiffUtils.Difference("$.length", 3, 2), arrayByPath.get("$.length"));
        assertEquals(new BeanDiffUtils.Difference("$[1]", 2, 9), arrayByPath.get("$[1]"));
        assertEquals(new BeanDiffUtils.Difference("$[2]", 3, null), arrayByPath.get("$[2]"));
    }

    @Test
    void equalLeafValuesBeyondDepthLimitAreNotReportedAsDifferences() {
        Node before = new Node(new String("leaf"));
        Node after = new Node(new String("leaf"));
        for (int i = 1; i <= 32; i++) {
            before = new Node(new String("leaf"), before);
            after = new Node(new String("leaf"), after);
        }

        assertTrue(BeanDiffUtils.diff(before, after).isEmpty());
    }

    /** 同一实例被两个字段共享时，两条路径的差异都必须出现（不能被当作“已访问”跳过）。 */
    @Test
    void sharedReferencesStillReportDifferencesOnEveryPath() {
        SharedHolder before = new SharedHolder();
        List<String> sharedBefore = Arrays.asList("x");
        before.a = sharedBefore;
        before.b = sharedBefore;

        SharedHolder after = new SharedHolder();
        List<String> sharedAfter = Arrays.asList("y");
        after.a = sharedAfter;
        after.b = sharedAfter;

        Map<String, BeanDiffUtils.Difference> byPath = byPath(BeanDiffUtils.diff(before, after));

        assertEquals(new BeanDiffUtils.Difference("$.a[0]", "x", "y"), byPath.get("$.a[0]"));
        assertEquals(new BeanDiffUtils.Difference("$.b[0]", "x", "y"), byPath.get("$.b[0]"));
    }

    /** 循环引用仍然必须终止，并且循环之外的差异照常上报。 */
    @Test
    void cyclesStillTerminateAfterPathStackChange() {
        Node before = new Node("a");
        Node after = new Node("b");
        before.next = before;
        after.next = after;

        Map<String, BeanDiffUtils.Difference> byPath = byPath(BeanDiffUtils.diff(before, after));

        assertEquals(1, byPath.size());
        assertEquals(new BeanDiffUtils.Difference("$.name", "a", "b"), byPath.get("$.name"));
    }

    static class SharedHolder {
        List<String> a;
        List<String> b;
    }

    private static User user(String name, int age, Address address, List<String> tags,
                             Map<String, String> attrs) {
        User user = new User();
        user.name = name;
        user.age = age;
        user.address = address;
        user.tags = tags;
        user.attrs = attrs;
        return user;
    }

    private static Map<String, String> mapOf(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static Map<String, BeanDiffUtils.Difference> byPath(List<BeanDiffUtils.Difference> differences) {
        Map<String, BeanDiffUtils.Difference> result = new LinkedHashMap<>();
        for (BeanDiffUtils.Difference difference : differences) {
            result.put(difference.path(), difference);
        }
        return result;
    }
}
