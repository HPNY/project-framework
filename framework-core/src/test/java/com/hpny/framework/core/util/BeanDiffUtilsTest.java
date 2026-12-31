package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
