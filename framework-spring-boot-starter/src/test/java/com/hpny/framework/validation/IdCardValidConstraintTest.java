package com.hpny.framework.validation;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdCardValidConstraintTest {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    private static final String RESIDENT_ID = "11010519491231002X";
    private static final String HONG_KONG_PERMIT = "810000199408230021";

    @Test
    void acceptsValidResidentId() {
        assertTrue(VALIDATOR.validate(new Holder(RESIDENT_ID)).isEmpty());
    }

    @Test
    void acceptsValidResidencePermit() {
        assertTrue(VALIDATOR.validate(new Holder(HONG_KONG_PERMIT)).isEmpty());
    }

    @Test
    void rejectsMalformedNumber() {
        assertFalse(VALIDATOR.validate(new Holder("110105194912310020")).isEmpty());
        assertFalse(VALIDATOR.validate(new Holder("12345")).isEmpty());
        assertFalse(VALIDATOR.validate(new Holder("E12345678")).isEmpty(), "护照不是身份证");
    }

    @Test
    void blankIsAllowedByDefault() {
        assertTrue(VALIDATOR.validate(new Holder(null)).isEmpty());
        assertTrue(VALIDATOR.validate(new Holder("")).isEmpty());
        assertTrue(VALIDATOR.validate(new Holder("   ")).isEmpty());
    }

    @Test
    void blankIsRejectedWhenConfigured() {
        assertFalse(VALIDATOR.validate(new RequiredHolder(null)).isEmpty(), "null 应被拒");
        assertFalse(VALIDATOR.validate(new RequiredHolder("  ")).isEmpty(), "空白应被拒");
        assertTrue(VALIDATOR.validate(new RequiredHolder(RESIDENT_ID)).isEmpty());
    }

    @Test
    void usesConfiguredMessage() {
        assertEquals("证件号码格式不正确",
                VALIDATOR.validate(new Holder("12345")).iterator().next().getMessage());
    }

    static class Holder {
        @IdCardValid
        private final String value;

        Holder(String value) {
            this.value = value;
        }
    }

    static class RequiredHolder {
        @IdCardValid(allowBlank = false)
        private final String value;

        RequiredHolder(String value) {
            this.value = value;
        }
    }
}
