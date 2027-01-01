package com.hpny.framework.example;

import com.hpny.framework.lock.RequestLockAspect;
import com.hpny.framework.logging.ApiLogAspect;
import com.hpny.framework.redis.RedisUtils;
import com.hpny.framework.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class DemoApplicationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    @Test
    void autoConfigurationRegistersFrameworkBeans() {
        assertNotNull(context.getBean(RedisUtils.class));
        assertNotNull(context.getBean(RequestLockAspect.class));
        assertNotNull(context.getBean(ApiLogAspect.class));
        assertTrue(context.getBeansOfType(JwtService.class).isEmpty(),
                "JWT 默认关闭时不应注册 JwtService");
    }

    @Test
    void jwtDemoEndpointsAreNotRegisteredWhenJwtIsDisabled() throws Exception {
        mockMvc.perform(post("/api/demo/jwt/token").param("subject", "alice"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("10404"));

        mockMvc.perform(get("/api/demo/jwt/verify").param("token", "any"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("10404"));
    }

    @Test
    void helloEchoesTraceIdAndFormatsResponse() throws Exception {
        mockMvc.perform(get("/api/demo/hello").param("name", "demo")
                        .header("X-Request-Id", "trace-hello-1234"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "trace-hello-1234"))
                .andExpect(jsonPath("$.code").value("10000"))
                .andExpect(jsonPath("$.message").value("操作成功"))
                .andExpect(jsonPath("$.result.message").value("Hello, demo!"))
                .andExpect(jsonPath("$.result.traceId").value("trace-hello-1234"))
                .andExpect(jsonPath("$.result.serverTime").isString());
    }

    @Test
    void apiLogContainsSanitizedRequestButNeverRawSecrets(CapturedOutput output) throws Exception {
        String password = "SuperSecret123!";
        String token = "Bearer abc.def.ghi";
        String body = "{\"username\":\"alice\",\"password\":\"" + password + "\","
                + "\"token\":\"" + token + "\",\"remark\":\"visible-note\"}";

        mockMvc.perform(post("/api/demo/echo")
                        .header("X-Request-Id", "trace-echo-1234")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "trace-echo-1234"))
                .andExpect(jsonPath("$.code").value("10000"))
                .andExpect(jsonPath("$.result.username").value("alice"))
                .andExpect(jsonPath("$.result.remark").value("visible-note"))
                .andExpect(jsonPath("$.result.password").doesNotExist())
                .andExpect(jsonPath("$.result.token").doesNotExist());

        String logs = output.getOut();
        assertTrue(logs.contains("api_call outcome=success"));
        assertTrue(logs.contains("target=DemoController.echo"));
        assertTrue(logs.contains("visible-note"));
        assertTrue(logs.contains("traceId=trace-echo-1234"));
        assertFalse(logs.contains(password));
        assertFalse(logs.contains(token));
    }

    @Test
    void validationAndBusinessErrorsUseUnifiedEnvelope() throws Exception {
        mockMvc.perform(post("/api/demo/echo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("用户名不能为空")))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("密码不能为空")));

        mockMvc.perform(get("/api/demo/business-error"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("10409"))
                .andExpect(jsonPath("$.message").value("演示业务异常：订单状态已变化"));
    }

    @Test
    void paginationValidatesAndReturnsMetadata() throws Exception {
        mockMvc.perform(get("/api/demo/page")
                        .param("pageNumber", "1")
                        .param("pageSize", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.list.length()").value(2))
                .andExpect(jsonPath("$.result.pageNumber").value(1))
                .andExpect(jsonPath("$.result.pageSize").value(2))
                .andExpect(jsonPath("$.result.totalNum").value(4))
                .andExpect(jsonPath("$.result.totalPage").value(2))
                .andExpect(jsonPath("$.result.hasNext").value(true));

        mockMvc.perform(get("/api/demo/page")
                        .param("pageNumber", "1")
                        .param("pageSize", "2")
                        .param("sortColumn", "password"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("不支持的排序字段")));
    }

    @Test
    void paginationSortDirectionFollowsPageUtilsParsing() throws Exception {
        // 带首尾空白的 desc 仍应降序：PageUtils 会 trim，控制器必须使用同一份解析结果。
        mockMvc.perform(get("/api/demo/page")
                        .param("pageNumber", "1")
                        .param("pageSize", "4")
                        .param("sortColumn", "name")
                        .param("sortOrder", " desc "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.list[0]").value("gamma"))
                .andExpect(jsonPath("$.result.list[1]").value("delta"))
                .andExpect(jsonPath("$.result.list[2]").value("beta"))
                .andExpect(jsonPath("$.result.list[3]").value("alpha"));

        // 空白排序字段在 PageUtils 中视为不排序，展示数据应保持原始顺序。
        mockMvc.perform(get("/api/demo/page")
                        .param("pageNumber", "1")
                        .param("pageSize", "10")
                        .param("sortColumn", " "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.list[0]").value("alpha"))
                .andExpect(jsonPath("$.result.list[1]").value("beta"))
                .andExpect(jsonPath("$.result.list[2]").value("gamma"))
                .andExpect(jsonPath("$.result.list[3]").value("delta"));
    }

    @Test
    void paginationRejectsInvalidSortOrderAndOutOfRangePagingParams() throws Exception {
        mockMvc.perform(get("/api/demo/page")
                        .param("sortColumn", "name")
                        .param("sortOrder", "sideways"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("排序方向")));

        mockMvc.perform(get("/api/demo/page").param("pageNumber", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("页码必须从 1 开始")));

        mockMvc.perform(get("/api/demo/page").param("pageSize", "201"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("每页条数")));
    }

    @Test
    void paginationWithHugePageNumberReturnsEmptyPageInsteadOfOverflow() throws Exception {
        mockMvc.perform(get("/api/demo/page")
                        .param("pageNumber", String.valueOf(Integer.MAX_VALUE))
                        .param("pageSize", "200"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.list.length()").value(0))
                .andExpect(jsonPath("$.result.pageNumber").value(Integer.MAX_VALUE))
                .andExpect(jsonPath("$.result.totalNum").value(4))
                .andExpect(jsonPath("$.result.totalPage").value(1))
                .andExpect(jsonPath("$.result.hasNext").value(false));
    }

    @Test
    void unknownEndpointReturnsUnified404() throws Exception {
        mockMvc.perform(get("/api/demo/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("10404"));
    }
}
