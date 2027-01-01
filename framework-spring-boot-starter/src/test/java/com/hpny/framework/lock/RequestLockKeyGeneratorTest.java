package com.hpny.framework.lock;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RequestLockKeyGeneratorTest {

    @Test
    void usesAnnotatedMethodParametersFirst() throws Exception {
        Method method = DirectService.class.getDeclaredMethod("submit", String.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        String key = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{"user-42"}), annotation);

        assertHashedKey(key, "order", DirectService.class, "submit");
        assertFalse(key.contains("user-42"), "锁 key 不应暴露原始参数值");
        assertNotEquals(key, RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{"user-43"}), annotation));
        assertNotEquals(key, RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{null}), annotation));
    }

    @Test
    void recursivelyFindsAnnotatedFieldsInNestedObjects() throws Exception {
        Method method = NestedService.class.getDeclaredMethod("submit", NestedRequest.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);
        Item item = new Item("sku-1");
        item.setNext(item);
        NestedRequest request = new NestedRequest("o-9", item);

        String key = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{request}), annotation);

        assertHashedKey(key, "order", NestedService.class, "submit");
        assertFalse(key.contains("o-9"));
        assertFalse(key.contains("sku-1"));
        assertEquals(key, RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{new NestedRequest("o-9", new Item("sku-1"))}), annotation));
    }

    @Test
    void selfReferencingAndDeeplyNestedContainersTerminate() throws Exception {
        Method method = NestedService.class.getDeclaredMethod("submit", NestedRequest.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);
        String baseline = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{new NestedRequest("o-9", new Item("sku-1"))}), annotation);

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

        String key = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{request, selfList, selfMap, deeplyNested}), annotation);

        assertHashedKey(key, "order", NestedService.class, "submit");
        assertEquals(baseline, key);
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

    @Test
    void annotatedArrayParameterProducesStableContentBasedKey() throws Exception {
        Method method = ArrayParamService.class.getDeclaredMethod("submit", long[].class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        String first = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{new long[]{1L, 2L, 3L}}), annotation);
        String second = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{new long[]{1L, 2L, 3L}}), annotation);
        String different = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{new long[]{1L, 2L, 4L}}), annotation);
        String reordered = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{new long[]{3L, 2L, 1L}}), annotation);

        assertHashedKey(first, "order", ArrayParamService.class, "submit");
        assertEquals(first, second, "相同内容的数组必须生成相同的锁 key");
        assertNotEquals(first, different);
        assertNotEquals(first, reordered, "数组必须保持元素顺序");
    }

    @Test
    void findsAnnotatedFieldsInsideArrayArgumentsAndPreservesOrder() throws Exception {
        Method method = ArrayFieldService.class.getDeclaredMethod("submit", ArrayHolder.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        String key = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{new ArrayHolder(new Item("sku-1"), new Item("sku-2"))}),
                annotation);
        String reversed = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{new ArrayHolder(new Item("sku-2"), new Item("sku-1"))}),
                annotation);

        assertHashedKey(key, "order", ArrayFieldService.class, "submit");
        assertFalse(key.contains("sku-1"));
        assertNotEquals(key, reversed, "数组内嵌套对象的顺序必须影响锁 key");
    }

    @Test
    void nestedListOfObjectsKeepsElementOrder() throws Exception {
        Method method = ListNestedService.class.getDeclaredMethod("submit", List.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        String firstKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{List.of(new Item("sku-1"), new Item("sku-2"))}),
                annotation);
        String secondKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{List.of(new Item("sku-2"), new Item("sku-1"))}),
                annotation);

        assertHashedKey(firstKey, "order", ListNestedService.class, "submit");
        assertNotEquals(firstKey, secondKey, "扫描模式下 List 必须保持元素顺序");
    }

    @Test
    void annotatedListParameterPreservesElementOrderAndAvoidsBoundaryAmbiguity() throws Exception {
        Method method = CollectionParamService.class.getDeclaredMethod("submitList", List.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        String first = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{List.of("a", "b")}), annotation);
        String same = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{List.of("a", "b")}), annotation);
        String reversed = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{List.of("b", "a")}), annotation);
        String boundaryOne = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{List.of("a", "bc")}), annotation);
        String boundaryTwo = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{List.of("ab", "c")}), annotation);

        assertHashedKey(first, "order", CollectionParamService.class, "submitList");
        assertEquals(first, same);
        assertNotEquals(first, reversed, "List 必须保持元素顺序");
        assertNotEquals(boundaryOne, boundaryTwo, "长度前缀编码必须避免元素边界歧义");
    }

    @Test
    void annotatedMapParameterIsIndependentOfIterationOrder() throws Exception {
        Method method = CollectionParamService.class.getDeclaredMethod("submitMap", Map.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        Map<String, Object> first = linkedMap(
                "b", List.of("x", "y"),
                "a", linkedMap("k1", 1, "k2", 2));
        Map<String, Object> second = linkedMap(
                "a", linkedMap("k2", 2, "k1", 1),
                "b", List.of("x", "y"));
        Map<String, Object> changed = linkedMap(
                "a", linkedMap("k2", 3, "k1", 1),
                "b", List.of("x", "y"));

        String firstKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{first}), annotation);
        String secondKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{second}), annotation);
        String changedKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{changed}), annotation);

        assertHashedKey(firstKey, "order", CollectionParamService.class, "submitMap");
        assertEquals(firstKey, secondKey, "Map 必须按键排序编码，嵌套 Map 的插入顺序也不能影响 key");
        assertNotEquals(firstKey, changedKey);
    }

    @Test
    void annotatedSetParameterIsIndependentOfIterationOrder() throws Exception {
        Method method = CollectionParamService.class.getDeclaredMethod("submitSet", Set.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        Set<String> first = new LinkedHashSet<>(List.of("user-1", "user-2", "user-3"));
        Set<String> second = new LinkedHashSet<>(List.of("user-3", "user-1", "user-2"));
        Set<String> changed = new LinkedHashSet<>(List.of("user-1", "user-2", "user-4"));

        String firstKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{first}), annotation);
        String secondKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{second}), annotation);
        String changedKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{changed}), annotation);

        assertHashedKey(firstKey, "order", CollectionParamService.class, "submitSet");
        assertEquals(firstKey, secondKey, "Set 必须按元素排序编码");
        assertNotEquals(firstKey, changedKey);
        assertFalse(firstKey.contains("user-1"));
    }

    @Test
    void nestedSetOfObjectsIsIndependentOfIterationOrder() throws Exception {
        Method method = NestedSetService.class.getDeclaredMethod("submit", Set.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        Set<Item> first = new LinkedHashSet<>(List.of(new Item("sku-1"), new Item("sku-2")));
        Set<Item> second = new LinkedHashSet<>(List.of(new Item("sku-2"), new Item("sku-1")));
        Set<Item> changed = new LinkedHashSet<>(List.of(new Item("sku-1"), new Item("sku-3")));

        String firstKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{first}), annotation);
        String secondKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{second}), annotation);
        String changedKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{changed}), annotation);

        assertHashedKey(firstKey, "order", NestedSetService.class, "submit");
        assertEquals(firstKey, secondKey, "Set 中嵌套对象的扫描顺序必须由规范化编码决定");
        assertNotEquals(firstKey, changedKey);
    }

    @Test
    void nestedMapOfObjectsIsScannedInCanonicalKeyOrder() throws Exception {
        Method method = MapNestedService.class.getDeclaredMethod("submit", Map.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        Map<String, Item> first = new LinkedHashMap<>();
        first.put("b", new Item("sku-2"));
        first.put("a", new Item("sku-1"));
        Map<String, Item> second = new LinkedHashMap<>();
        second.put("a", new Item("sku-1"));
        second.put("b", new Item("sku-2"));
        Map<String, Item> changed = new LinkedHashMap<>();
        changed.put("a", new Item("sku-1"));
        changed.put("b", new Item("sku-3"));

        String firstKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{first}), annotation);
        String secondKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{second}), annotation);
        String changedKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{changed}), annotation);

        assertHashedKey(firstKey, "order", MapNestedService.class, "submit");
        assertEquals(firstKey, secondKey, "扫描模式下 Map 必须按键排序后遍历值");
        assertNotEquals(firstKey, changedKey);
    }

    @Test
    void pojoKeyValueIsStableAndDoesNotUseIdentityToString() throws Exception {
        Method method = CollectionParamService.class.getDeclaredMethod("submitPayload", Payload.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        Payload first = new Payload("张三", 30, linkedMap("role", "admin", "level", 1));
        Payload second = new Payload("张三", 30, linkedMap("level", 1, "role", "admin"));
        Payload changed = new Payload("李四", 30, linkedMap("role", "admin", "level", 1));

        String firstKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{first}), annotation);
        String secondKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{second}), annotation);
        String changedKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{changed}), annotation);

        assertHashedKey(firstKey, "order", CollectionParamService.class, "submitPayload");
        assertEquals(firstKey, secondKey,
                "相同内容的 POJO 必须生成相同 key，不能依赖 Object.toString 身份哈希");
        assertNotEquals(firstKey, changedKey);
        assertFalse(firstKey.contains("张三"));
        assertFalse(firstKey.contains("admin"));
    }

    @Test
    void fieldsAreSortedByNameRegardlessOfDeclarationOrHierarchy() throws Exception {
        Method alpha = FieldOrderService.class.getDeclaredMethod("submit", AlphaRequest.class);
        Method beta = FieldOrderService.class.getDeclaredMethod("submit", BetaRequest.class);
        String alphaKey = RequestLockKeyGenerator.generateKey(
                pointcut(alpha, new Object[]{new AlphaRequest("1", "2")}),
                alpha.getAnnotation(RequestLock.class));
        String betaKey = RequestLockKeyGenerator.generateKey(
                pointcut(beta, new Object[]{new BetaRequest("2", "1")}),
                beta.getAnnotation(RequestLock.class));

        assertHashedKey(alphaKey, "order", FieldOrderService.class, "submit");
        assertEquals(alphaKey, betaKey, "嵌套对象字段必须按名称排序，不能依赖反射声明顺序");

        Method child = FieldOrderService.class.getDeclaredMethod("submit", ChildRequest.class);
        Method flat = FieldOrderService.class.getDeclaredMethod("submit", FlatRequest.class);
        String childKey = RequestLockKeyGenerator.generateKey(
                pointcut(child, new Object[]{new ChildRequest("t-1", "u-1")}),
                child.getAnnotation(RequestLock.class));
        String flatKey = RequestLockKeyGenerator.generateKey(
                pointcut(flat, new Object[]{new FlatRequest("u-1", "t-1")}),
                flat.getAnnotation(RequestLock.class));

        assertHashedKey(childKey, "order", FieldOrderService.class, "submit");
        assertEquals(childKey, flatKey, "父类字段必须参与扫描，并与同类名字段保持一致的排序");
        assertFalse(childKey.contains("t-1"));
    }

    @Test
    void selfReferencingAnnotatedValuesTerminateAndRemainOrderIndependent() throws Exception {
        Method method = CollectionParamService.class.getDeclaredMethod("submitObject", Object.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        Map<String, Object> firstMap = new LinkedHashMap<>();
        firstMap.put("self", firstMap);
        firstMap.put("name", "order-1");
        Map<String, Object> secondMap = new LinkedHashMap<>();
        secondMap.put("name", "order-1");
        secondMap.put("self", secondMap);

        String firstKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{firstMap}), annotation);
        String secondKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{secondMap}), annotation);

        assertHashedKey(firstKey, "order", CollectionParamService.class, "submitObject");
        assertEquals(firstKey, secondKey, "自引用 Map 必须按 key 排序并稳定截断循环引用");

        CyclicPayload firstPayload = new CyclicPayload("x");
        firstPayload.setSelf(firstPayload);
        CyclicPayload secondPayload = new CyclicPayload("x");
        secondPayload.setSelf(secondPayload);
        String firstPayloadKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{firstPayload}), annotation);
        String secondPayloadKey = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{secondPayload}), annotation);

        assertHashedKey(firstPayloadKey, "order", CollectionParamService.class, "submitObject");
        assertEquals(firstPayloadKey, secondPayloadKey, "自引用对象必须稳定截断循环引用");
        assertNotEquals(firstPayloadKey, RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{new CyclicPayload("y")}), annotation));
    }

    @Test
    void fallsBackToParameterNameAndHandlesNullValue() throws Exception {
        Method method = ParameterNameService.class.getDeclaredMethod("submit", String.class);
        RequestLock annotation = method.getAnnotation(RequestLock.class);

        String named = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{"u-1"}), annotation);
        String nullValue = RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{null}), annotation);

        assertHashedKey(named, "order", ParameterNameService.class, "submit");
        assertHashedKey(nullValue, "order", ParameterNameService.class, "submit");
        assertNotEquals(named, nullValue);
        assertEquals(nullValue, RequestLockKeyGenerator.generateKey(
                pointcut(method, new Object[]{null}), annotation));
    }

    private void assertHashedKey(String key, String prefix, Class<?> declaringClass, String methodName) {
        String expectedPrefix = prefix + ":v2:" + declaringClass.getSimpleName() + "." + methodName + ":";
        assertTrue(key.startsWith(expectedPrefix), "锁 key 前缀不符合预期: " + key);
        String digest = key.substring(expectedPrefix.length());
        assertTrue(digest.matches("[0-9a-f]{64}"), "锁 key 摘要必须是 64 位小写十六进制: " + key);
    }

    private static Map<String, Object> linkedMap(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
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
        @RequestLock(prefix = "order")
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

    static class ArrayParamService {
        @RequestLock(prefix = "order")
        void submit(@RequestKeyParam("ids") long[] ids) {
        }
    }

    static class ArrayHolder {
        private final Item[] items;

        ArrayHolder(Item... items) {
            this.items = items;
        }
    }

    static class ArrayFieldService {
        @RequestLock(prefix = "order")
        void submit(ArrayHolder holder) {
        }
    }

    static class CollectionParamService {
        @RequestLock(prefix = "order")
        void submitList(@RequestKeyParam("values") List<String> values) {
        }

        @RequestLock(prefix = "order")
        void submitMap(@RequestKeyParam("filters") Map<String, Object> filters) {
        }

        @RequestLock(prefix = "order")
        void submitSet(@RequestKeyParam("ids") Set<String> ids) {
        }

        @RequestLock(prefix = "order")
        void submitPayload(@RequestKeyParam("payload") Payload payload) {
        }

        @RequestLock(prefix = "order")
        void submitObject(@RequestKeyParam("value") Object value) {
        }
    }

    static class NestedSetService {
        @RequestLock(prefix = "order")
        void submit(Set<Item> items) {
        }
    }

    static class ListNestedService {
        @RequestLock(prefix = "order")
        void submit(List<Item> items) {
        }
    }

    static class MapNestedService {
        @RequestLock(prefix = "order")
        void submit(Map<String, Item> items) {
        }
    }

    static class Payload {
        private final String name;
        private final int age;
        private final Map<String, Object> attributes;

        Payload(String name, int age, Map<String, Object> attributes) {
            this.name = name;
            this.age = age;
            this.attributes = attributes;
        }
    }

    static class CyclicPayload {
        private final String name;
        private CyclicPayload self;

        CyclicPayload(String name) {
            this.name = name;
        }

        void setSelf(CyclicPayload self) {
            this.self = self;
        }
    }

    static class FieldOrderService {
        @RequestLock(prefix = "order")
        void submit(AlphaRequest request) {
        }

        @RequestLock(prefix = "order")
        void submit(BetaRequest request) {
        }

        @RequestLock(prefix = "order")
        void submit(ChildRequest request) {
        }

        @RequestLock(prefix = "order")
        void submit(FlatRequest request) {
        }
    }

    static class AlphaRequest {
        @RequestKeyParam
        private final String a;
        @RequestKeyParam
        private final String b;

        AlphaRequest(String a, String b) {
            this.a = a;
            this.b = b;
        }
    }

    static class BetaRequest {
        @RequestKeyParam
        private final String b;
        @RequestKeyParam
        private final String a;

        BetaRequest(String b, String a) {
            this.b = b;
            this.a = a;
        }
    }

    static class BaseRequest {
        @RequestKeyParam("tenant")
        private final String tenant;

        BaseRequest(String tenant) {
            this.tenant = tenant;
        }
    }

    static class ChildRequest extends BaseRequest {
        @RequestKeyParam("userId")
        private final String userId;

        ChildRequest(String tenant, String userId) {
            super(tenant);
            this.userId = userId;
        }
    }

    static class FlatRequest {
        @RequestKeyParam("userId")
        private final String userId;
        @RequestKeyParam("tenant")
        private final String tenant;

        FlatRequest(String userId, String tenant) {
            this.userId = userId;
            this.tenant = tenant;
        }
    }

    static class ParameterNameService {
        @RequestLock(prefix = "order")
        void submit(@RequestKeyParam String userId) {
        }
    }
}
