package com.hpny.framework.lock;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RequestLockKeyGeneratorTest {

    @Test
    void usesAnnotatedMethodParametersFirst() throws Exception {
        Method method = DirectService.class.getDeclaredMethod("submit", String.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        String key = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{"user-42"}), annotation);

        assertEquals("order:DirectService.submit:userId=user-42", key);
    }

    @Test
    void recursivelyFindsAnnotatedFieldsInNestedObjectsAndCollections() throws Exception {
        Method method = NestedService.class.getDeclaredMethod("submit", NestedRequest.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);
        Item item = new Item("sku-1");
        item.setNext(item);
        NestedRequest request = new NestedRequest("o-9", item);

        String key = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{request}), annotation);

        assertEquals("order:NestedService.submit:orderId=o-9|sku=sku-1", key);
    }

    @Test
    void selfReferencingAndDeeplyNestedContainersTerminate() throws Exception {
        Method method = NestedService.class.getDeclaredMethod("submit", NestedRequest.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        NestedRequest request = new NestedRequest("o-9", new Item("sku-1"));

        List<Object> selfList = new ArrayList<>();
        selfList.add(selfList);

        Map<String, Object> selfMap = new HashMap<>();
        selfMap.put("self", selfMap);

        Object deeplyNested = "leaf";
        for (int i = 0; i < 2000; i++) {
            List<Object> wrapper = new ArrayList<>();
            wrapper.add(deeplyNested);
            deeplyNested = wrapper;
        }

        // 修复前这三类容器都会抛 StackOverflowError；修复后必须正常截断并生成 key。
        String key = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{request, selfList, selfMap, deeplyNested}), annotation);

        assertEquals("order:NestedService.submit:orderId=o-9|sku=sku-1", key);
    }

    @Test
    void failsClearlyWhenNoKeyParameterIsPresent() throws Exception {
        Method method = MissingKeyService.class.getDeclaredMethod("submit", String.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> RequestLockKeyGenerator.generateKey(
                        pointcut(method, new Object[]{"value"}), annotation));
        assertEquals(true, ex.getMessage().contains("@RequestKeyParam"));
    }

    private ProceedingJoinPoint pointcut(Method method, Object[] args) {
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.getMethod()).thenReturn(method);
        when(joinPoint.getArgs()).thenReturn(args);
        return joinPoint;
    }

    static class DirectService {
        @RequestLock(prefix = "order")
        void submit(@RequestKeyParam("userId") String userId) {
        }
    }

    static class NestedService {
        @RequestLock(prefix = "order", delimiter = "|")
        void submit(NestedRequest request) {
        }
    }

    static class MissingKeyService {
        @RequestLock(prefix = "order")
        void submit(String value) {
        }
    }

    static class NestedRequest {
        @RequestKeyParam("orderId")
        private final String orderId;
        private final Item item;

        NestedRequest(String orderId, Item item) {
            this.orderId = orderId;
            this.item = item;
        }
    }

    static class Item {
        @RequestKeyParam("sku")
        private final String sku;
        private Item next;

        Item(String sku) {
            this.sku = sku;
        }

        void setNext(Item next) {
            this.next = next;
        }
    }
}
