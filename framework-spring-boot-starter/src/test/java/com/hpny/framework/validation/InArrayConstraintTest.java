package com.hpny.framework.validation;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InArrayConstraintTest {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void acceptsValuesInTheAllowedSet() {
        assertTrue(VALIDATOR.validate(new StrictHolder("A")).isEmpty());
        assertTrue(VALIDATOR.validate(new StrictHolder("B")).isEmpty());
    }

    @Test
    void rejectsValueOutsideTheSetAndUsesConfiguredMessage() {
        Set<ConstraintViolation<StrictHolder>> violations = VALIDATOR.validate(new StrictHolder("C"));

        assertEquals(1, violations.size());
        assertEquals("状态不合法", violations.iterator().next().getMessage());
    }

    @Test
    void nullFollowsAllowBlankSetting() {
        // 默认放行；allowBlank=false 时 null 也被拒绝，此时约束同时承担非空校验，
        // 不需要再叠加 @NotBlank。
        assertTrue(VALIDATOR.validate(new LenientHolder(null)).isEmpty());
        assertFalse(VALIDATOR.validate(new StrictHolder(null)).isEmpty());
    }

    @Test
    void blankIsRejectedWhenAllowBlankIsFalse() {
        assertFalse(VALIDATOR.validate(new StrictHolder("")).isEmpty());
        assertFalse(VALIDATOR.validate(new StrictHolder("   ")).isEmpty());
    }

    @Test
    void blankIsAllowedByDefault() {
        assertTrue(VALIDATOR.validate(new LenientHolder("")).isEmpty());
        assertTrue(VALIDATOR.validate(new LenientHolder("  ")).isEmpty());
    }

    @Test
    void ignoreCaseOnlyAffectsComparison() {
        assertTrue(VALIDATOR.validate(new CaseInsensitiveHolder("asc")).isEmpty());
        assertTrue(VALIDATOR.validate(new CaseInsensitiveHolder("DESC")).isEmpty());
        assertFalse(VALIDATOR.validate(new CaseSensitiveHolder("asc")).isEmpty());
    }

    static class StrictHolder {
        @InArray(values = {"A", "B"}, allowBlank = false, message = "状态不合法")
        private final String value;

        StrictHolder(String value) {
            this.value = value;
        }
    }

    static class LenientHolder {
        @InArray(values = {"A", "B"})
        private final String value;

        LenientHolder(String value) {
            this.value = value;
        }
    }

    static class CaseInsensitiveHolder {
        @InArray(values = {"ASC", "DESC"}, ignoreCase = true)
        private final String value;

        CaseInsensitiveHolder(String value) {
            this.value = value;
        }
    }

    static class CaseSensitiveHolder {
        @InArray(values = {"ASC", "DESC"})
        private final String value;

        CaseSensitiveHolder(String value) {
            this.value = value;
        }
    }
}
