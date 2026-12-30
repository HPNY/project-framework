package com.hpny.framework.validation;

import com.hpny.framework.web.BusinessException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ValidationUtilsTest {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    private final ValidationUtils validationUtils = new ValidationUtils(VALIDATOR);

    @Test
    void passesWhenAllConstraintsHold() {
        validationUtils.validate(new Form("alice", 20));
    }

    @Test
    void throwsBusinessExceptionWithFormattedMessage() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> validationUtils.validate(new Form("", 0)));

        assertEquals("10400", ex.getCode());
        assertEquals(400, ex.getHttpStatus());
        assertTrue(ex.getMessage().contains("name: 姓名不能为空"), "消息应含字段名: " + ex.getMessage());
        assertTrue(ex.getMessage().contains("age: 年龄必须大于 0"), "消息应含字段名: " + ex.getMessage());
    }

    @Test
    void returnsViolationsWithoutThrowing() {
        Set<ConstraintViolation<Form>> violations = validationUtils.violations(new Form("", 0));

        assertEquals(2, violations.size());
    }

    @Test
    void returnsEmptySetWhenValid() {
        assertTrue(validationUtils.violations(new Form("bob", 1)).isEmpty());
    }

    @Test
    void supportsGroupValidation() {
        GroupedForm form = new GroupedForm();
        form.name = "alice";
        form.code = "";

        // 默认分组不校验 CreateGroup 上的约束
        assertTrue(validationUtils.violations(form).isEmpty(), "默认分组应忽略仅属于 CreateGroup 的约束");

        Set<ConstraintViolation<GroupedForm>> violations =
                validationUtils.violations(form, CreateGroup.class);
        assertEquals(1, violations.size(), "指定分组后应命中编号校验");

        assertThrows(BusinessException.class, () -> validationUtils.validate(form, CreateGroup.class));
    }

    @Test
    void rejectsNullObject() {
        assertThrows(NullPointerException.class, () -> validationUtils.validate(null));
        assertThrows(NullPointerException.class, () -> validationUtils.violations(null));
    }

    @Test
    void messageIsNotEmptyForSingleViolation() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> validationUtils.validate(new Form("", 5)));
        assertNotNull(ex.getMessage());
        assertFalse(ex.getMessage().isEmpty());
    }

    public interface CreateGroup {
    }

    public static class Form {
        @NotBlank(message = "姓名不能为空")
        private final String name;

        @Min(value = 1, message = "年龄必须大于 0")
        private final int age;

        public Form(String name, int age) {
            this.name = name;
            this.age = age;
        }

        public String getName() {
            return name;
        }

        public int getAge() {
            return age;
        }
    }

    public static class GroupedForm {
        @NotBlank(message = "姓名不能为空")
        private String name;

        @NotBlank(message = "编号不能为空", groups = CreateGroup.class)
        private String code;

        public String getName() {
            return name;
        }

        public String getCode() {
            return code;
        }
    }
}
