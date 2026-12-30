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
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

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

    /**
     * 请求 {@code Accept: application/xml} 而服务端只能产出 JSON：内容协商失败必须返回 406，
     * 不能被 {@code Exception} 兜底成 500（把"格式不支持"报成"服务崩溃"）。
     *
     * <p>这里只断言状态码：响应体为空是符合 HTTP 语义的——客户端声明的 Accept 中没有任何
     * 服务端能产出的格式，因此错误体同样无法序列化。关键是状态码从 500 变成了正确的 406。</p>
     */
    @Test
    void notAcceptableMediaTypeReturns406() throws Exception {
        mockMvc.perform(get("/hello").accept(MediaType.APPLICATION_XML))
                .andExpect(status().isNotAcceptable());
    }

    /** 上传超过服务端上限应返回 413，而不是 500。 */
    @Test
    void uploadTooLargeReturns413() throws Exception {
        mockMvc.perform(get("/too-large"))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.code").value("10413"))
                .andExpect(jsonPath("$.message").value("请求内容过大"));
    }

    /** 异步请求超时的语义是 503（可安全重试），不是 500。 */
    @Test
    void asyncTimeoutReturns503() throws Exception {
        mockMvc.perform(get("/async-timeout"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("10503"));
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

        @GetMapping("/too-large")
        public ApiResponse<Void> tooLarge() {
            throw new MaxUploadSizeExceededException(1024L);
        }

        @GetMapping("/async-timeout")
        public ApiResponse<Void> asyncTimeout() {
            throw new AsyncRequestTimeoutException();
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
