package com.hpny.framework.autoconfigure;

import com.hpny.framework.web.ValidationExceptionHandler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/**
 * 校验异常（{@code ConstraintViolationException}）处理自动装配；仅在 Servlet Web 应用且
 * classpath 中存在 Jakarta Validation 时生效。
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = {
        "jakarta.validation.Validator",
        "jakarta.validation.ConstraintViolationException",
        "org.springframework.web.servlet.DispatcherServlet"
})
public class FrameworkValidationWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ValidationExceptionHandler validationExceptionHandler() {
        return new ValidationExceptionHandler();
    }
}
