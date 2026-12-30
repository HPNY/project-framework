package com.hpny.framework.core.util;

import java.beans.BeanInfo;
import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Bean 与 {@code Map<String, Object>} 的互转。
 *
 * <p>典型场景：把实体/查询对象转成 Map 供 MyBatis、@Cacheable key、Excel 导出或日志使用；
 * 把前端传来的 Map、配置中心内容或 Redis Hash 转回 DTO。</p>
 *
 * <p>实现基于 JDK 自带的 {@link Introspector}，只认标准 getter/setter，不引入额外依赖。
 * 与常见的"反射遍历字段"写法相比，它遵守 JavaBeans 语义：只处理可读属性，
 * 不会把静态字段、 transient 字段或计算属性带进来。</p>
 */
public final class BeanMapUtils {

    private BeanMapUtils() {
    }

    /**
     * 把 Bean 的可读属性转成 Map，键为属性名；值为 {@code null} 的属性会被跳过。
     *
     * @param bean 源对象，不能为 {@code null}
     * @return 属性名到属性值的 Map，保持属性声明顺序
     * @throws NullPointerException 入参为 {@code null}
     * @throws IllegalStateException 读取属性失败（getter 抛异常、内省失败等）
     */
    public static Map<String, Object> beanToMap(Object bean) {
        return beanToMap(bean, false);
    }

    /**
     * 把 Bean 的可读属性转成 Map。
     *
     * @param bean        源对象，不能为 {@code null}
     * @param includeNull 是否保留值为 {@code null} 的属性
     * @return 属性名到属性值的 Map
     */
    public static Map<String, Object> beanToMap(Object bean, boolean includeNull) {
        Objects.requireNonNull(bean, "bean 不能为 null");
        Map<String, Object> result = new LinkedHashMap<>();
        for (PropertyDescriptor property : propertiesOf(bean.getClass())) {
            Method getter = property.getReadMethod();
            if (getter == null) {
                continue;
            }
            Object value = invoke(bean, getter);
            if (value != null || includeNull) {
                result.put(property.getName(), value);
            }
        }
        return result;
    }

    /**
     * 把 Map 转成 Bean，按属性名匹配并调用 setter。
     *
     * <p>类型处理规则：类型兼容时直接赋值；目标是 {@link String} 时用
     * {@link String#valueOf(Object)} 转换；其余不兼容的情况抛异常，
     * 避免静默丢数据。Map 中多余的键会被忽略。</p>
     *
     * @param map 源 Map，可为 {@code null}（返回一个空 Bean）
     * @param type 目标类型，需要有无参构造器与 setter
     * @param <T>  目标类型
     * @return 填充后的实例
     * @throws IllegalStateException 构造、赋值失败，或存在无法转换的属性
     */
    public static <T> T mapToBean(Map<String, ?> map, Class<T> type) {
        Objects.requireNonNull(type, "type 不能为 null");
        T target = newInstance(type);
        if (map == null || map.isEmpty()) {
            return target;
        }
        for (PropertyDescriptor property : propertiesOf(type)) {
            Method setter = property.getWriteMethod();
            if (setter == null || !map.containsKey(property.getName())) {
                continue;
            }
            Object value = map.get(property.getName());
            try {
                setter.invoke(target, coerce(value, setter.getParameterTypes()[0], property.getName(), type));
            } catch (IllegalAccessException | InvocationTargetException ex) {
                throw new IllegalStateException("写入属性失败: " + property.getName(), ex);
            }
        }
        return target;
    }

    private static PropertyDescriptor[] propertiesOf(Class<?> type) {
        try {
            BeanInfo info = Introspector.getBeanInfo(type, Object.class);
            return info.getPropertyDescriptors();
        } catch (IntrospectionException ex) {
            throw new IllegalStateException("无法内省类型: " + type.getName(), ex);
        }
    }

    private static Object invoke(Object target, Method getter) {
        try {
            getter.setAccessible(true);
            return getter.invoke(target);
        } catch (IllegalAccessException | InvocationTargetException | RuntimeException ex) {
            throw new IllegalStateException("读取属性失败: " + getter.getName(), ex);
        }
    }

    private static <T> T newInstance(Class<T> type) {
        try {
            return type.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(type.getName() + " 需要可用的无参构造器", ex);
        }
    }

    private static Object coerce(Object value, Class<?> targetType, String property, Class<?> owner) {
        if (value == null) {
            if (targetType.isPrimitive()) {
                throw new IllegalStateException("属性 " + property + " 是基本类型，不能从 null 赋值");
            }
            return null;
        }
        if (targetType.isInstance(value)) {
            return value;
        }
        if (targetType == String.class) {
            return String.valueOf(value);
        }
        if (targetType.isPrimitive() || Number.class.isAssignableFrom(targetType)) {
            Object coerced = coerceNumber(value, targetType);
            if (coerced != null) {
                return coerced;
            }
        }
        throw new IllegalStateException("属性 " + owner.getSimpleName() + "." + property
                + " 无法从 " + value.getClass().getName() + " 转换为 " + targetType.getName());
    }

    private static Object coerceNumber(Object value, Class<?> targetType) {
        Number number = value instanceof Number
                ? (Number) value
                : parseNumber(String.valueOf(value).trim());
        if (number == null) {
            return null;
        }
        if (targetType == int.class || targetType == Integer.class) {
            return number.intValue();
        }
        if (targetType == long.class || targetType == Long.class) {
            return number.longValue();
        }
        if (targetType == double.class || targetType == Double.class) {
            return number.doubleValue();
        }
        if (targetType == float.class || targetType == Float.class) {
            return number.floatValue();
        }
        if (targetType == short.class || targetType == Short.class) {
            return number.shortValue();
        }
        if (targetType == byte.class || targetType == Byte.class) {
            return number.byteValue();
        }
        return null;
    }

    private static Number parseNumber(String text) {
        try {
            return new java.math.BigDecimal(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
