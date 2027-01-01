package com.hpny.framework.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.method.MethodValidationException;
import org.springframework.validation.method.MethodValidationResult;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.lang.reflect.Method;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    /** 缺少必填请求头 / Cookie 属于客户端参数错误（400），不能被兜底成 500。 */
    @Test
    void missingHeaderAndCookieAreReportedAsBadRequest() throws Exception {
        mockMvc.perform(get("/header"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value("缺少必填请求头: X-Token"));

        mockMvc.perform(get("/header").header("X-Token", "abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("abc"));

        mockMvc.perform(get("/cookie"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value("缺少必填 Cookie: sid"));
    }

    /** 代码主动抛出的 ResponseStatusException 必须保留其声明的状态码与原因，而不是变成 500。 */
    @Test
    void responseStatusExceptionKeepsItsHttpStatusAndReason() throws Exception {
        mockMvc.perform(get("/gone"))
                .andExpect(status().is(410))
                .andExpect(jsonPath("$.code").value("10410"))
                .andExpect(jsonPath("$.message").value("接口已下线"));

        mockMvc.perform(get("/missing-status"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("10404"))
                .andExpect(jsonPath("$.message").value("资源不存在"));

        ResponseEntity<ApiResponse<Void>> unavailable = new GlobalExceptionHandler()
                .handleResponseStatus(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE),
                        new MockHttpServletRequest());
        assertEquals(503, unavailable.getStatusCode().value());
        assertEquals("10503", unavailable.getBody().getCode());
        assertEquals("服务暂时不可用，请稍后重试", unavailable.getBody().getMessage());
    }

    /** 表单/查询参数类型转换失败的消息不应回显 Spring 内部类型名与转换细节。 */
    @Test
    void bindingFailureDoesNotLeakInternalTypeDetails() throws Exception {
        mockMvc.perform(get("/bind").param("age", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value("age: 参数不合法"))
                .andExpect(jsonPath("$.message").value(not(containsString("java.lang"))))
                .andExpect(jsonPath("$.message").value(not(containsString("Failed to convert"))));
    }

    /** Spring 6 方法参数校验与 AOP 聚合校验异常都应是 400，并带参数名与提示。 */
    @Test
    void methodValidationExceptionsAreReportedAsBadRequest() throws Exception {
        Method method = TestController.class.getDeclaredMethod("header", String.class);
        MethodParameter parameter = new MethodParameter(method, 0);
        parameter.initParameterNameDiscovery(new DefaultParameterNameDiscoverer());
        // Spring 6.2 起 3 参/6 参构造器已弃用，改用带 sourceLookup 的公开构造器。
        ParameterValidationResult validationResult = new ParameterValidationResult(parameter, "",
                Collections.singletonList(
                        new DefaultMessageSourceResolvable(new String[]{"NotBlank.message"}, null, "请求头不能为空")),
                null, null, null, (error, type) -> null);
        MethodValidationResult result = MethodValidationResult.create(new TestController(), method,
                Collections.singletonList(validationResult));
        GlobalExceptionHandler handler = new GlobalExceptionHandler();

        ResponseEntity<ApiResponse<Void>> handlerResponse = handler.handleHandlerMethodValidation(
                new HandlerMethodValidationException(result), new MockHttpServletRequest());
        assertEquals(400, handlerResponse.getStatusCode().value());
        assertEquals("10400", handlerResponse.getBody().getCode());
        assertEquals("token: 请求头不能为空", handlerResponse.getBody().getMessage());

        ResponseEntity<ApiResponse<Void>> methodResponse = handler.handleMethodValidation(
                new MethodValidationException(result), new MockHttpServletRequest());
        assertEquals(400, methodResponse.getStatusCode().value());
        assertEquals("10400", methodResponse.getBody().getCode());
        assertEquals("token: 请求头不能为空", methodResponse.getBody().getMessage());
    }

    /** Spring 6.1+ 内置的方法参数校验（@RequestParam + 约束注解）应真实走通 400 映射。 */
    @Test
    void builtInMethodParameterValidationIsReportedAsBadRequest() throws Exception {
        mockMvc.perform(get("/validate-count").param("count", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value("count: 数量必须大于 0"));

        mockMvc.perform(get("/validate-count").param("count", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value(2));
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

        @GetMapping("/header")
        public ApiResponse<String> header(@RequestHeader("X-Token") String token) {
            return ApiResponse.success(token);
        }

        @GetMapping("/cookie")
        public ApiResponse<String> cookie(@CookieValue("sid") String sid) {
            return ApiResponse.success(sid);
        }

        @GetMapping("/gone")
        public ApiResponse<Void> gone() {
            throw new ResponseStatusException(HttpStatus.GONE, "接口已下线");
        }

        @GetMapping("/missing-status")
        public ApiResponse<Void> missingStatus() {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        @GetMapping("/bind")
        public ApiResponse<String> bind(@ModelAttribute BindForm form) {
            return ApiResponse.success(form.getName());
        }

        @GetMapping("/validate-count")
        public ApiResponse<Integer> validateCount(
                @RequestParam @Min(value = 1, message = "数量必须大于 0") int count) {
            return ApiResponse.success(count);
        }
    }

    static class BindForm {
        private String name;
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
