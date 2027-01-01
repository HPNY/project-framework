package com.hpny.app.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 系统信息接口测试：默认 MOCK Web 环境，不监听真实端口、不依赖 Redis。
 */
@SpringBootTest
@AutoConfigureMockMvc
class SystemEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    /** 由 Maven 资源过滤写入；不直接断言字面量，复制仓库后改版本号不会让本测试失败。 */
    @org.springframework.beans.factory.annotation.Value("${app.version:unknown}")
    private String expectedVersion;

    @Test
    void infoReturnsApplicationNameVersionAndProfile() throws Exception {
        mockMvc.perform(get("/api/v1/system/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("10000"))
                .andExpect(jsonPath("$.message").value("操作成功"))
                .andExpect(jsonPath("$.result.name").value("project-application"))
                .andExpect(jsonPath("$.result.version").value(expectedVersion))
                .andExpect(jsonPath("$.result.profile").isNotEmpty());
    }

    @Test
    void versionIsFilteredByMavenNotAPlaceholder() {
        // 若绕过 Maven 直接运行原始资源，app.version 会保留 @project.version@ 占位符
        org.junit.jupiter.api.Assertions.assertNotNull(expectedVersion);
        org.junit.jupiter.api.Assertions.assertFalse(expectedVersion.isBlank(), "版本不应为空");
        org.junit.jupiter.api.Assertions.assertFalse(expectedVersion.contains("@project.version@"),
                "版本未被 Maven 资源过滤，检查是否通过 Maven 构建运行");
    }
}
