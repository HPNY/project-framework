package com.hpny.framework.web;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorCodeTest {

    @Test
    void convertsEnumToCodeAndBack() {
        assertEquals("10400", CommonErrorCode.BAD_REQUEST.getCode());
        assertEquals(Optional.of(CommonErrorCode.BAD_REQUEST),
                ErrorCode.fromCode(CommonErrorCode.class, "10400"));
        assertEquals(Optional.of(CommonErrorCode.SERVICE_UNAVAILABLE),
                ErrorCode.fromCode(CommonErrorCode.class, "10503"));
    }

    @Test
    void unknownOrNullCodeIsExplicitlyRejected() {
        assertTrue(ErrorCode.fromCode(CommonErrorCode.class, "99999").isEmpty());
        assertTrue(ErrorCode.fromCode(CommonErrorCode.class, null).isEmpty());
        assertEquals(CommonErrorCode.NOT_FOUND,
                ErrorCode.requireFromCode(CommonErrorCode.class, "10404"));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ErrorCode.requireFromCode(CommonErrorCode.class, "99999"));
        assertTrue(error.getMessage().contains("99999"));
        assertThrows(NullPointerException.class, () -> ErrorCode.fromCode(null, "10400"));
    }

    @Test
    void worksWithCustomBusinessErrorCodeEnum() {
        assertEquals(Optional.of(BusinessError.STOCK_NOT_ENOUGH),
                ErrorCode.fromCode(BusinessError.class, "20001"));
        assertEquals("20001", BusinessError.STOCK_NOT_ENOUGH.getCode());
        assertTrue(ErrorCode.fromCode(BusinessError.class, "20002").isEmpty());
    }

    enum BusinessError implements ErrorCode {
        STOCK_NOT_ENOUGH("20001", "库存不足", 409);

        private final String code;
        private final String message;
        private final int httpStatus;

        BusinessError(String code, String message, int httpStatus) {
            this.code = code;
            this.message = message;
            this.httpStatus = httpStatus;
        }

        @Override
        public String getCode() {
            return code;
        }

        @Override
        public String getMessage() {
            return message;
        }

        @Override
        public int getHttpStatus() {
            return httpStatus;
        }
    }
}
