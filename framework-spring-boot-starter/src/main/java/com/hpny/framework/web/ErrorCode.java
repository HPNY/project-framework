package com.hpny.framework.web;

import java.util.Objects;
import java.util.Optional;

/**
 * 业务错误码契约。业务模块可定义自己的枚举实现该接口，而不必修改框架代码。
 */
public interface ErrorCode {

    String getCode();

    String getMessage();

    int getHttpStatus();

    /**
     * 按错误码查找实现该接口的枚举常量，未知错误码返回 {@link Optional#empty()}。
     *
     * <p>若枚举中存在重复 code，返回声明顺序中的第一个；{@code code} 为 {@code null} 或不存在时
     * 均返回空。需要“未知即失败”语义时使用 {@link #requireFromCode(Class, String)}。</p>
     *
     * @param enumType 实现 {@link ErrorCode} 的枚举类型，不能为 {@code null}
     * @param code     业务错误码
     */
    static <E extends Enum<E> & ErrorCode> Optional<E> fromCode(Class<E> enumType, String code) {
        Objects.requireNonNull(enumType, "enumType 不能为 null");
        if (code == null) {
            return Optional.empty();
        }
        for (E constant : enumType.getEnumConstants()) {
            if (code.equals(constant.getCode())) {
                return Optional.of(constant);
            }
        }
        return Optional.empty();
    }

    /**
     * 按错误码查找枚举常量，未知错误码抛出 {@link IllegalArgumentException}。
     */
    static <E extends Enum<E> & ErrorCode> E requireFromCode(Class<E> enumType, String code) {
        return fromCode(enumType, code)
                .orElseThrow(() -> new IllegalArgumentException("未知错误码: " + code));
    }
}
