package com.hpny.framework.validation;

import com.hpny.framework.web.BusinessException;
import com.hpny.framework.web.CommonErrorCode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 编程式参数校验。
 *
 * <p>解决三个 {@code @Valid} 覆盖不到的场景：</p>
 * <ol>
 *   <li><b>分组校验</b>：同一个 DTO 在"创建"与"更新"时校验规则不同（例如更新时主键必填）；</li>
 *   <li><b>Service 层手动校验</b>：不在 Controller 入口、但仍需校验的对象（定时任务参数、消息体）；</li>
 *   <li><b>拿到结构化结果自己处理</b>：{@link #violations} 返回原始集合而不是直接抛异常。</li>
 * </ol>
 *
 * <p>校验失败统一抛 {@link BusinessException}（HTTP 400 / 错误码 {@code 10400}），
 * 消息格式与 {@link com.hpny.framework.web.GlobalExceptionHandler} 保持一致（{@code 字段: 提示; ...}），
 * 因此无论从入口还是 Service 层失败，前端看到的结构都一样。</p>
 *
 * <pre>{@code
 * @Service
 * public class OrderService {
 *     private final ValidationUtils validation;
 *
 *     public void create(CreateOrderRequest request) {
 *         validation.validate(request);
 *         // ...
 *     }
 *
 *     public void update(UpdateOrderRequest request) {
 *         validation.validate(request, UpdateGroup.class);
 *     }
 * }
 * }</pre>
 */
public class ValidationUtils {

    private final Validator validator;

    /**
     * @param validator Spring 容器中的 {@link Validator}，不能为 {@code null}
     */
    public ValidationUtils(Validator validator) {
        this.validator = Objects.requireNonNull(validator, "validator 不能为 null");
    }

    /**
     * 校验对象，失败时抛 {@link BusinessException}。
     *
     * @param object 待校验对象，不能为 {@code null}
     * @param <T>    对象类型
     * @throws BusinessException 存在校验失败项
     */
    public <T> void validate(T object) {
        validate(object, new Class<?>[0]);
    }

    /**
     * 按分组校验对象，失败时抛 {@link BusinessException}。
     *
     * @param object 待校验对象，不能为 {@code null}
     * @param groups 校验分组；为空表示使用默认分组
     * @param <T>    对象类型
     * @throws BusinessException 存在校验失败项
     */
    public <T> void validate(T object, Class<?>... groups) {
        Set<ConstraintViolation<T>> violations = violations(object, groups);
        if (!violations.isEmpty()) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, format(violations));
        }
    }

    /**
     * 返回校验失败项，不抛异常。
     *
     * @param object 待校验对象，不能为 {@code null}
     * @param groups 校验分组；为空表示使用默认分组
     * @param <T>    对象类型
     * @return 校验失败项；全部通过时为空集合
     */
    public <T> Set<ConstraintViolation<T>> violations(T object, Class<?>... groups) {
        Objects.requireNonNull(object, "object 不能为 null");
        if (groups == null || groups.length == 0) {
            return validator.validate(object);
        }
        return validator.validate(object, groups);
    }

    private String format(Set<? extends ConstraintViolation<?>> violations) {
        return violations.stream()
                .map(this::formatOne)
                .distinct()
                .collect(Collectors.joining("; "));
    }

    private String formatOne(ConstraintViolation<?> violation) {
        String path = violation.getPropertyPath() == null ? "" : violation.getPropertyPath().toString();
        return (path.isEmpty() ? "" : path + ": ") + violation.getMessage();
    }
}
