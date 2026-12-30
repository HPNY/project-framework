package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeanMapUtilsTest {

    @Test
    void beanToMapUsesGettersAndSkipsNulls() {
        Person person = new Person();
        person.setName("alice");
        person.setAge(30);

        Map<String, Object> map = BeanMapUtils.beanToMap(person);

        assertEquals("alice", map.get("name"));
        assertEquals(30, map.get("age"));
        assertFalse(map.containsKey("email"), "null 属性默认跳过");
        assertFalse(map.containsKey("class"), "不能把 class 属性带进来");
    }

    @Test
    void beanToMapCanKeepNulls() {
        Map<String, Object> map = BeanMapUtils.beanToMap(new Person(), true);

        assertTrue(map.containsKey("email"));
        assertNull(map.get("email"));
    }

    @Test
    void beanToMapDropsWriteOnlyProperties() {
        // 只有 setter 没有 getter 的属性不可读，不应出现在结果里
        Map<String, Object> map = BeanMapUtils.beanToMap(new WriteOnlyBean(), true);
        assertFalse(map.containsKey("secret"));
    }

    @Test
    void mapToBeanFillsMatchingPropertiesAndIgnoresUnknownKeys() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", "bob");
        map.put("age", 25);
        map.put("unknownKey", "ignored");

        Person person = BeanMapUtils.mapToBean(map, Person.class);

        assertEquals("bob", person.getName());
        assertEquals(25, person.getAge());
    }

    @Test
    void mapToBeanCoercesStringToNumberAndNumberToString() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("age", "42");
        map.put("name", 12345);

        Person person = BeanMapUtils.mapToBean(map, Person.class);

        assertEquals(42, person.getAge());
        assertEquals("12345", person.getName());
    }

    @Test
    void mapToBeanAcceptsNullAndEmptyMap() {
        assertNotNull(BeanMapUtils.mapToBean(null, Person.class));
        assertNull(BeanMapUtils.mapToBean(null, Person.class).getName());
        assertNull(BeanMapUtils.mapToBean(new LinkedHashMap<>(), Person.class).getName());
    }

    @Test
    void rejectsNullArguments() {
        // 与框架其余工具一致：null 入参统一抛 NullPointerException
        assertThrows(NullPointerException.class, () -> BeanMapUtils.beanToMap(null));
        assertThrows(NullPointerException.class, () -> BeanMapUtils.mapToBean(new LinkedHashMap<>(), null));
    }

    @Test
    void reportsIncompatibleConversionInsteadOfSilentlyDroppingData() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("age", "not-a-number");

        assertThrows(IllegalStateException.class, () -> BeanMapUtils.mapToBean(map, Person.class));
    }

    @Test
    void requiresANoArgConstructor() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("value", "x");
        assertThrows(IllegalStateException.class, () -> BeanMapUtils.mapToBean(map, NoDefaultConstructor.class));
    }

    public static class Person {
        private String name;
        private Integer age;
        private String email;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Integer getAge() {
            return age;
        }

        public void setAge(Integer age) {
            this.age = age;
        }

        public String getEmail() {
            return email;
        }

        public void setEmail(String email) {
            this.email = email;
        }
    }

    public static class WriteOnlyBean {
        public void setSecret(String secret) {
            // 只有 setter，没有 getter
        }
    }

    public static class NoDefaultConstructor {
        public NoDefaultConstructor(String value) {
            // 刻意不提供无参构造器
        }

        public void setValue(String value) {
            // setter
        }
    }
}
