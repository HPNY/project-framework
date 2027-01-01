package com.hpny.app.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.app.repository.ExampleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 示例业务接口测试：使用 @SpringBootTest + @AutoConfigureMockMvc（默认 MOCK Web 环境），
 * 不启动真实端口、不依赖 Redis；每个用例前清空内存仓储，保证互不影响。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ExampleEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ExampleRepository exampleRepository;

    @BeforeEach
    void resetData() {
        exampleRepository.deleteAll();
    }

    /** 创建示例并返回主键；断言统一响应结构，供其它用例复用。 */
    private long createExample(String name, String description, Boolean enabled) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("description", description);
        if (enabled != null) {
            body.put("enabled", enabled);
        }
        MvcResult result = mockMvc.perform(post("/api/v1/examples")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("10000"))
                .andExpect(jsonPath("$.message").value("操作成功"))
                .andReturn();
        JsonNode root = objectMapper.readTree(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return root.path("result").path("id").asLong();
    }

    @Test
    void createReturnsUnifiedResponseAndDefaultsEnabled() throws Exception {
        mockMvc.perform(post("/api/v1/examples")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"alpha\",\"description\":\"第一个示例\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("10000"))
                .andExpect(jsonPath("$.message").value("操作成功"))
                .andExpect(jsonPath("$.result.id").isNumber())
                .andExpect(jsonPath("$.result.name").value("alpha"))
                .andExpect(jsonPath("$.result.description").value("第一个示例"))
                .andExpect(jsonPath("$.result.enabled").value(true))
                .andExpect(jsonPath("$.result.createdAt").isString())
                .andExpect(jsonPath("$.result.updatedAt").isString());
    }

    @Test
    void createRejectsInvalidRequestWithUnifiedValidationError() throws Exception {
        // @NotBlank 校验失败：HTTP 400 + 统一错误码 10400，message 带字段名与中文提示。
        mockMvc.perform(post("/api/v1/examples")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"   \",\"description\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(containsString("名称不能为空")));

        // @Size 校验失败：名称超过 64 个字符。
        String tooLongName = "a".repeat(65);
        mockMvc.perform(post("/api/v1/examples")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + tooLongName + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(containsString("名称长度不能超过 64 个字符")));
    }

    @Test
    void createRejectsDuplicateNameWithConflict() throws Exception {
        createExample("alpha", "已存在", null);

        // 内存示例用 synchronized + findByName 在单实例内保证名称唯一，重复创建返回 409 统一响应。
        mockMvc.perform(post("/api/v1/examples")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"alpha\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("10409"))
                .andExpect(jsonPath("$.message").value(containsString("示例名称已存在")));
    }

    @Test
    void pageReturnsMetadataAndSupportsWhitelistedSort() throws Exception {
        createExample("gamma", null, null);
        createExample("alpha", null, null);
        createExample("beta", null, null);

        // 升序第 1 页：alpha、beta，共 3 条 / 2 页。
        mockMvc.perform(get("/api/v1/examples")
                        .param("pageNumber", "1")
                        .param("pageSize", "2")
                        .param("sortColumn", "name")
                        .param("sortOrder", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("10000"))
                .andExpect(jsonPath("$.result.list.length()").value(2))
                .andExpect(jsonPath("$.result.list[0].name").value("alpha"))
                .andExpect(jsonPath("$.result.list[1].name").value("beta"))
                .andExpect(jsonPath("$.result.pageNumber").value(1))
                .andExpect(jsonPath("$.result.pageSize").value(2))
                .andExpect(jsonPath("$.result.totalNum").value(3))
                .andExpect(jsonPath("$.result.totalPage").value(2))
                .andExpect(jsonPath("$.result.hasPrevious").value(false))
                .andExpect(jsonPath("$.result.hasNext").value(true));

        // 降序第 2 页（sortOrder 带首尾空白也应按 PageUtils 的 trim 规则识别为 desc）：只剩 alpha。
        mockMvc.perform(get("/api/v1/examples")
                        .param("pageNumber", "2")
                        .param("pageSize", "2")
                        .param("sortColumn", "name")
                        .param("sortOrder", " desc "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.list.length()").value(1))
                .andExpect(jsonPath("$.result.list[0].name").value("alpha"))
                .andExpect(jsonPath("$.result.pageNumber").value(2))
                .andExpect(jsonPath("$.result.hasPrevious").value(true))
                .andExpect(jsonPath("$.result.hasNext").value(false));
    }

    @Test
    void pageRejectsInvalidParamsAndSortFields() throws Exception {
        mockMvc.perform(get("/api/v1/examples").param("pageNumber", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(containsString("页码必须从 1 开始")));

        mockMvc.perform(get("/api/v1/examples").param("pageSize", "201"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(containsString("每页条数")));

        // 排序字段不在白名单内：PageUtils 抛 400，避免把前端输入直接当排序属性。
        mockMvc.perform(get("/api/v1/examples").param("sortColumn", "password"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(containsString("不支持的排序字段")));

        mockMvc.perform(get("/api/v1/examples")
                        .param("sortColumn", "name")
                        .param("sortOrder", "sideways"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(containsString("排序方向")));
    }

    @Test
    void getByIdReturnsExampleAndUnknownIdReturns404() throws Exception {
        long id = createExample("bravo", "可查询", true);

        mockMvc.perform(get("/api/v1/examples/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("10000"))
                // 小整数由 JsonPath 解析为 Integer，必须按 int 比较，直接传 long 会因类型不同而失败。
                .andExpect(jsonPath("$.result.id").value((int) id))
                .andExpect(jsonPath("$.result.name").value("bravo"))
                .andExpect(jsonPath("$.result.enabled").value(true));

        mockMvc.perform(get("/api/v1/examples/{id}", 999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("10404"))
                .andExpect(jsonPath("$.message").value(containsString("示例不存在")));
    }

    @Test
    void updateReplacesFieldsAndChecksUniqueness() throws Exception {
        long id = createExample("alpha", "旧描述", true);
        createExample("beta", null, null);

        mockMvc.perform(put("/api/v1/examples/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"alpha-2\",\"description\":\"新描述\",\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("10000"))
                .andExpect(jsonPath("$.result.id").value((int) id))
                .andExpect(jsonPath("$.result.name").value("alpha-2"))
                .andExpect(jsonPath("$.result.description").value("新描述"))
                .andExpect(jsonPath("$.result.enabled").value(false));

        // enabled 为空时保持原值（仍为 false）。
        mockMvc.perform(put("/api/v1/examples/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"alpha-3\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.name").value("alpha-3"))
                .andExpect(jsonPath("$.result.enabled").value(false));

        // 改成已存在的名称返回 409。
        mockMvc.perform(put("/api/v1/examples/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"beta\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("10409"))
                .andExpect(jsonPath("$.message").value(containsString("示例名称已存在")));

        // 更新不存在的记录返回 404。
        mockMvc.perform(put("/api/v1/examples/{id}", 999999L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"nobody\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("10404"));
    }

    @Test
    void deleteRemovesExampleAndSecondDeleteReturns404() throws Exception {
        long id = createExample("charlie", null, null);

        mockMvc.perform(delete("/api/v1/examples/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("10000"))
                .andExpect(jsonPath("$.message").value("操作成功"));

        mockMvc.perform(get("/api/v1/examples/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("10404"));

        mockMvc.perform(delete("/api/v1/examples/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("10404"));
    }

    @Test
    void apiLogRecordsSuccessWithTraceId(CapturedOutput output) throws Exception {
        mockMvc.perform(post("/api/v1/examples")
                        .header("X-Request-Id", "trace-example-0001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"logged-example\",\"description\":\"visible-note\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "trace-example-0001"))
                .andExpect(jsonPath("$.code").value("10000"));

        String logs = output.getOut();
        assertTrue(logs.contains("api_call outcome=success"), logs);
        assertTrue(logs.contains("target=ExampleController.create"), logs);
        assertTrue(logs.contains("traceId=trace-example-0001"), logs);
    }
}
