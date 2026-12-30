package com.hpny.framework.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void returnsBusinessCodeMessageAndHttpStatus() throws Exception {
        mockMvc.perform(get("/business"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("10409"))
                .andExpect(jsonPath("$.message").value("订单状态已变化"));
    }

    @Test
    void validationErrorsListFieldMessages() throws Exception {
        mockMvc.perform(post("/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"age\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(containsString("name: 姓名不能为空")))
                .andExpect(jsonPath("$.message").value(containsString("age: 年龄必须大于 0")));
    }

    @Test
    void malformedJsonUsesFixedSafeMessage() throws Exception {
        mockMvc.perform(post("/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value("请求体缺失或格式错误"));
    }

    @Test
    void missingAndMistypedRequestParametersAreReported() throws Exception {
        mockMvc.perform(get("/missing"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("缺少必填参数: value"));

        mockMvc.perform(get("/number").param("value", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("参数类型错误: value"));
    }

    @Test
    void unsupportedMethodReturns405() throws Exception {
        mockMvc.perform(post("/hello"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("10405"));
    }

    @Test
    void unexpectedExceptionDoesNotLeakDetails() throws Exception {
        mockMvc.perform(get("/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("10500"))
                .andExpect(jsonPath("$.message").value("系统异常，请联系管理员"))
                .andExpect(jsonPath("$.message").value(not(containsString("database"))));
    }

    @RestController
    static class TestController {

        @GetMapping("/business")
        public ApiResponse<Void> business() {
            throw new BusinessException(CommonErrorCode.CONFLICT, "订单状态已变化");
        }

        @GetMapping("/unexpected")
        public ApiResponse<Void> unexpected() {
            throw new IllegalStateException("secret database detail");
        }

        @PostMapping("/validate")
        public ApiResponse<Payload> validate(@Valid @RequestBody Payload payload) {
            return ApiResponse.success(payload);
        }

        @GetMapping("/missing")
        public ApiResponse<String> missing(@RequestParam String value) {
            return ApiResponse.success(value);
        }

        @GetMapping("/number")
        public ApiResponse<Integer> number(@RequestParam int value) {
            return ApiResponse.success(value);
        }

        @GetMapping("/hello")
        public ApiResponse<String> hello() {
            return ApiResponse.success("hello");
        }
    }

    static class Payload {
        @NotBlank(message = "姓名不能为空")
        private String name;

        @Min(value = 1, message = "年龄必须大于 0")
        private Integer age;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Integer getAge() {
            return age;
        }

        public void setAge(Integer age) {
            this.age = age;
        }
    }
}
