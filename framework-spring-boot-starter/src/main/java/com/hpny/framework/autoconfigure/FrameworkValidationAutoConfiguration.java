package com.hpny.framework.autoconfigure;

import com.hpny.framework.validation.ValidationUtils;
import jakarta.validation.Validator;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 编程式校验自动装配；仅在 classpath 中存在 Jakarta Validation 时生效。
 */
@AutoConfiguration
@ConditionalOnClass(name = "jakarta.validation.Validator")
public class FrameworkValidationAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ValidationUtils validationUtils(Validator validator) {
        return new ValidationUtils(validator);
    }
}
