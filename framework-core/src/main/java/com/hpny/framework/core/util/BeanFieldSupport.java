package com.hpny.framework.core.util;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * 反射字段遍历的公共支持（包内可见）。
 */
final class BeanFieldSupport {

    private BeanFieldSupport() {
    }

    /** 收集类及其父类中可比较/可扫描的实例字段（跳过 static 与 synthetic）。 */
    static List<Field> fieldsOf(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                fields.add(field);
            }
        }
        return fields;
    }

    /**
     * 是否为不应继续展开的简单值/JDK 类型（集合、Map、数组由调用方先行单独处理）。
     */
    static boolean isSimpleType(Class<?> type) {
        if (type.isPrimitive() || type.isEnum()) {
            return true;
        }
        if (type == String.class || type == Boolean.class || type == Character.class
                || Number.class.isAssignableFrom(type)) {
            return true;
        }
        String name = type.getName();
        return name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jakarta.")
                || name.startsWith("sun.") || name.startsWith("jdk.");
    }

    static boolean isTraversableBean(Class<?> type) {
        return !isSimpleType(type) && !type.isInterface() && !type.isArray();
    }

    static Object read(Field field, Object target) {
        try {
            if (!field.canAccess(target)) {
                field.setAccessible(true);
            }
            return field.get(target);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            throw new IllegalStateException("读取字段失败: " + field.getDeclaringClass().getName()
                    + "." + field.getName(), ex);
        }
    }
}
