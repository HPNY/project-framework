package com.hpny.framework.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * {@link InArray} 的校验器。取值集合在 {@code initialize} 阶段转成 {@link Set}，
 * 避免每次校验都做线性扫描；同时按 {@code ignoreCase} 预先归一化。
 */
public class InArrayConstraint implements ConstraintValidator<InArray, CharSequence> {

    private Set<String> allowed = Collections.emptySet();
    private boolean ignoreCase;
    private boolean allowBlank;

    @Override
    public void initialize(InArray constraintAnnotation) {
        this.ignoreCase = constraintAnnotation.ignoreCase();
        this.allowBlank = constraintAnnotation.allowBlank();
        Set<String> values = new HashSet<>();
        for (String value : constraintAnnotation.values()) {
            if (value != null) {
                values.add(normalize(value));
            }
        }
        this.allowed = Collections.unmodifiableSet(values);
    }

    @Override
    public boolean isValid(CharSequence value, ConstraintValidatorContext context) {
        // null 与空白都不在允许集合内，是否放行由 allowBlank 统一决定
        if (!StringUtils.hasText(value)) {
            return allowBlank;
        }
        return allowed.contains(normalize(value.toString()));
    }

    private String normalize(String value) {
        return ignoreCase ? value.trim().toLowerCase(Locale.ROOT) : value.trim();
    }
}
