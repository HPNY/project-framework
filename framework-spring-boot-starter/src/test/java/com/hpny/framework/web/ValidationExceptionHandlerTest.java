package com.hpny.framework.web;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ValidationExceptionHandlerTest {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    private final ValidationExceptionHandler handler = new ValidationExceptionHandler();

    @Test
    void formatsConstraintViolationsAsBadRequest() {
        Set<ConstraintViolation<Form>> violations = VALIDATOR.validate(new Form(""));
        ConstraintViolationException ex = new ConstraintViolationException(violations);

        ResponseEntity<ApiResponse<Void>> response =
                handler.handleConstraintViolation(ex, new MockHttpServletRequest());

        assertEquals(400, response.getStatusCode().value());
        assertEquals("10400", response.getBody().getCode());
        assertTrue(response.getBody().getMessage().contains("name: 姓名不能为空"),
                "消息应含字段名: " + response.getBody().getMessage());
    }

    @Test
    void fallsBackToDefaultMessageWhenThereAreNoViolations() {
        ConstraintViolationException ex =
                new ConstraintViolationException("empty", Collections.<ConstraintViolation<?>>emptySet());

        ResponseEntity<ApiResponse<Void>> response =
                handler.handleConstraintViolation(ex, new MockHttpServletRequest());

        assertEquals(400, response.getStatusCode().value());
        assertEquals("10400", response.getBody().getCode());
        assertEquals(CommonErrorCode.BAD_REQUEST.getMessage(), response.getBody().getMessage());
    }

    /**
     * ValidationExceptionHandler 的 @Order 必须高于 GlobalExceptionHandler，
     * 否则 ConstraintViolationException 会先被 Exception 兜底成 500。
     */
    @Test
    void validationAdviceTakesPrecedenceOverCatchAllHandler() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(new GlobalExceptionHandler(), new ValidationExceptionHandler())
                .build();

        mockMvc.perform(get("/constraint"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("name: 姓名不能为空")));
    }

    static class Form {
        @NotBlank(message = "姓名不能为空")
        private final String name;

        Form(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }
    }

    @RestController
    static class ThrowingController {
        @GetMapping("/constraint")
        public ApiResponse<Void> constraint() {
            Set<ConstraintViolation<Form>> violations = VALIDATOR.validate(new Form(""));
            throw new ConstraintViolationException(violations);
        }
    }
}
