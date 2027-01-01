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

    @Test
    void mapToBeanCoercesExactIntegralValuesAndRejectsTruncationOrOverflow() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("intValue", "\u3000 42 \u00A0");
        map.put("longValue", "9223372036854775807");
        map.put("byteValue", 127);
        map.put("shortValue", -32768);
        map.put("doubleValue", "1.5");
        map.put("floatValue", 2.5d);

        NumberBean bean = BeanMapUtils.mapToBean(map, NumberBean.class);

        assertEquals(42, bean.getIntValue());
        assertEquals(Long.MAX_VALUE, bean.getLongValue());
        assertEquals((byte) 127, bean.getByteValue());
        assertEquals((short) -32768, bean.getShortValue());
        assertEquals(1.5d, bean.getDoubleValue());
        assertEquals(2.5f, bean.getFloatValue());

        Map<String, Object> fractional = new LinkedHashMap<>();
        fractional.put("intValue", "42.9");
        assertThrows(IllegalStateException.class, () -> BeanMapUtils.mapToBean(fractional, NumberBean.class));

        Map<String, Object> fractionalNumber = new LinkedHashMap<>();
        fractionalNumber.put("longValue", 1.5d);
        assertThrows(IllegalStateException.class, () -> BeanMapUtils.mapToBean(fractionalNumber, NumberBean.class));

        Map<String, Object> byteOverflow = new LinkedHashMap<>();
        byteOverflow.put("byteValue", 300);
        assertThrows(IllegalStateException.class, () -> BeanMapUtils.mapToBean(byteOverflow, NumberBean.class));

        Map<String, Object> intOverflow = new LinkedHashMap<>();
        intOverflow.put("intValue", Long.MAX_VALUE);
        assertThrows(IllegalStateException.class, () -> BeanMapUtils.mapToBean(intOverflow, NumberBean.class));

        Map<String, Object> longOverflow = new LinkedHashMap<>();
        longOverflow.put("longValue", "9223372036854775808");
        assertThrows(IllegalStateException.class, () -> BeanMapUtils.mapToBean(longOverflow, NumberBean.class));
    }

    @Test
    void mapToBeanRejectsNullForPrimitiveProperty() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("intValue", null);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> BeanMapUtils.mapToBean(map, NumberBean.class));
        assertTrue(ex.getMessage().contains("intValue"), ex.getMessage());
    }

    @Test
    void beanToMapWrapsGetterFailureInIllegalStateException() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> BeanMapUtils.beanToMap(new ExplodingBean()));
        assertTrue(ex.getMessage().contains("读取属性失败"), ex.getMessage());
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

    public static class NumberBean {
        private int intValue;
        private long longValue;
        private short shortValue;
        private byte byteValue;
        private double doubleValue;
        private float floatValue;

        public int getIntValue() {
            return intValue;
        }

        public void setIntValue(int intValue) {
            this.intValue = intValue;
        }

        public long getLongValue() {
            return longValue;
        }

        public void setLongValue(long longValue) {
            this.longValue = longValue;
        }

        public short getShortValue() {
            return shortValue;
        }

        public void setShortValue(short shortValue) {
            this.shortValue = shortValue;
        }

        public byte getByteValue() {
            return byteValue;
        }

        public void setByteValue(byte byteValue) {
            this.byteValue = byteValue;
        }

        public double getDoubleValue() {
            return doubleValue;
        }

        public void setDoubleValue(double doubleValue) {
            this.doubleValue = doubleValue;
        }

        public float getFloatValue() {
            return floatValue;
        }

        public void setFloatValue(float floatValue) {
            this.floatValue = floatValue;
        }
    }

    public static class ExplodingBean {
        public String getBoom() {
            throw new IllegalStateException("boom");
        }
    }
}
