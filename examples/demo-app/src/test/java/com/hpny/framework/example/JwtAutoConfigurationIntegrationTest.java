package com.hpny.framework.example;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.security.JwtService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "framework.jwt.enabled=true",
        "framework.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "framework.jwt.clock-skew=0s"
})
@AutoConfigureMockMvc
class JwtAutoConfigurationIntegrationTest {

    @Autowired
    private JwtService jwtService;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void registersJwtServiceWhenEnabledAndConfigured() {
        assertNotNull(jwtService);
        String token = jwtService.createToken("alice");
        Claims claims = jwtService.parse(token);
        assertEquals("alice", claims.getSubject());
        assertEquals("project-framework", claims.getIssuer());
    }

    @Test
    void jwtEndpointsIssueAndVerifyToken() throws Exception {
        MvcResult issueResult = mockMvc.perform(post("/api/demo/jwt/token").param("subject", "alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.token").isString())
                .andReturn();
        String token = objectMapper.readTree(issueResult.getResponse().getContentAsString())
                .path("result").path("token").asText();

        mockMvc.perform(get("/api/demo/jwt/verify").param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.subject").value("alice"))
                .andExpect(jsonPath("$.result.issuer").value("project-framework"));

        mockMvc.perform(get("/api/demo/jwt/verify").param("token", "invalid-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("10401"))
                .andExpect(jsonPath("$.result").doesNotExist());
    }

    @Test
    void blankTokenIsRejectedAsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/demo/jwt/verify").param("token", ""))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("10401"))
                .andExpect(jsonPath("$.message").value("登录凭证不能为空"));
    }

    @Test
    void verifyWithoutTokenParameterReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/demo/jwt/verify"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("10400"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("token")));
    }
}
