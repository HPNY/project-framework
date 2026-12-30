package com.hpny.framework.validation;

import com.hpny.framework.core.util.IdCardUtils;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.util.StringUtils;

/**
 * {@link IdCardValid} 的校验器，规则委托给 {@link IdCardUtils}，避免两处校验逻辑漂移。
 */
public class IdCardValidConstraint implements ConstraintValidator<IdCardValid, CharSequence> {

    private boolean allowBlank;

    @Override
    public void initialize(IdCardValid constraintAnnotation) {
        this.allowBlank = constraintAnnotation.allowBlank();
    }

    @Override
    public boolean isValid(CharSequence value, ConstraintValidatorContext context) {
        // null 与空白都不在允许集合内，是否放行由 allowBlank 统一决定
        if (!StringUtils.hasText(value)) {
            return allowBlank;
        }
        return IdCardUtils.isValid(value.toString());
    }
}
