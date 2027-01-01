package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnnotatedFieldUtilsTest {

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.FIELD)
    @interface Audit {
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.FIELD)
    @interface Other {
    }

    static class BaseEntity {
        @Audit
        private String baseId = "B-1";
    }

    static class Customer {
        @Audit
        private final String email;

        Customer(String email) {
            this.email = email;
        }
    }

    static class LineItem {
        @Audit
        private final BigDecimal price;

        LineItem(String price) {
            this.price = new BigDecimal(price);
        }
    }

    static class Order extends BaseEntity {
        @Audit
        private final String orderNo;
        private final Customer customer;
        private final List<LineItem> items;
        private final Map<String, LineItem> itemMap;
        @Audit
        private final String nullable;
        @Other
        private final String remark = "ignored";

        Order(String orderNo, Customer customer, List<LineItem> items,
              Map<String, LineItem> itemMap, String nullable) {
            this.orderNo = orderNo;
            this.customer = customer;
            this.items = items;
            this.itemMap = itemMap;
            this.nullable = nullable;
        }
    }

    @Test
    void collectsAnnotatedFieldsAcrossNestedBeansCollectionsMapsAndSuperclass() {
        Order order = new Order("O-1", new Customer("a@example.com"),
                Arrays.asList(new LineItem("10.00"), new LineItem("20.00")),
                Collections.singletonMap("gift", new LineItem("30.00")), null);

        Map<String, Object> result = AnnotatedFieldUtils.scan(order, Audit.class);

        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("orderNo", "O-1");
        expected.put("customer.email", "a@example.com");
        expected.put("items[0].price", new BigDecimal("10.00"));
        expected.put("items[1].price", new BigDecimal("20.00"));
        expected.put("itemMap[gift].price", new BigDecimal("30.00"));
        expected.put("nullable", null);
        expected.put("baseId", "B-1");
        assertEquals(expected, result);
        assertTrue(result.containsKey("nullable"));
        assertNull(result.get("nullable"));
    }

    @Test
    void handlesNullRootAndRejectsNullAnnotationType() {
        assertTrue(AnnotatedFieldUtils.scan(null, Audit.class).isEmpty());
        assertThrows(NullPointerException.class, () -> AnnotatedFieldUtils.scan(new Order("O-1", null,
                Collections.emptyList(), Collections.emptyMap(), null), null));
    }

    @Test
    void ignoresFieldsWithOtherAnnotationsAndDoesNotIncludeThemInResult() {
        Order order = new Order("O-1", new Customer("a@example.com"),
                Collections.emptyList(), Collections.emptyMap(), "value");

        Map<String, Object> result = AnnotatedFieldUtils.scan(order, Other.class);

        assertEquals(Collections.singletonMap("remark", "ignored"), result);
    }

    @Test
    void cycleIsTraversedOnceWithoutInfiniteRecursion() {
        Node a = new Node("a");
        Node b = new Node("b");
        a.next = b;
        b.next = a;

        Map<String, Object> result = AnnotatedFieldUtils.scan(a, Audit.class);

        assertEquals(2, result.size());
        assertEquals("a", result.get("name"));
        assertEquals("b", result.get("next.name"));
    }

    @Test
    void rootCollectionUsesIndexedPaths() {
        List<Customer> customers = Arrays.asList(new Customer("x@example.com"), new Customer("y@example.com"));

        Map<String, Object> result = AnnotatedFieldUtils.scan(customers, Audit.class);

        assertEquals(2, result.size());
        assertEquals("x@example.com", result.get("[0].email"));
        assertEquals("y@example.com", result.get("[1].email"));
    }

    @Test
    void scansRootMapsAndArraysWithIndexedPaths() {
        Map<String, LineItem> rootMap = new LinkedHashMap<>();
        rootMap.put("gift", new LineItem("30.00"));
        assertEquals(Collections.singletonMap("[gift].price", new BigDecimal("30.00")),
                AnnotatedFieldUtils.scan(rootMap, Audit.class));

        LineItem[] array = {new LineItem("10.00"), new LineItem("20.00")};
        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("[0].price", new BigDecimal("10.00"));
        expected.put("[1].price", new BigDecimal("20.00"));
        assertEquals(expected, AnnotatedFieldUtils.scan(array, Audit.class));
    }

    @Test
    void sharedReferenceIsExpandedOnceAndDepthIsCappedAt32() {
        Customer shared = new Customer("shared@example.com");
        Map<String, Object> sharedResult = AnnotatedFieldUtils.scan(Arrays.asList(shared, shared), Audit.class);
        assertEquals(Collections.singletonMap("[0].email", "shared@example.com"), sharedResult);

        Node node = new Node("n33");
        for (int i = 32; i >= 0; i--) {
            Node parent = new Node("n" + i);
            parent.next = node;
            node = parent;
        }
        Map<String, Object> deepResult = AnnotatedFieldUtils.scan(node, Audit.class);
        assertEquals(33, deepResult.size(), deepResult.keySet().toString());
        assertEquals("n32", deepResult.get("next.".repeat(32) + "name"));
        assertFalse(deepResult.containsKey("next.".repeat(33) + "name"));
    }

    static class Node {
        @Audit
        private final String name;
        private Node next;

        Node(String name) {
            this.name = name;
        }
    }
}
