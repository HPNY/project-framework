package com.hpny.framework.example;

import com.hpny.framework.security.JwtService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(properties = {
        "framework.jwt.enabled=true",
        "framework.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "framework.jwt.clock-skew=0s"
})
class JwtAutoConfigurationIntegrationTest {

    @Autowired
    private JwtService jwtService;

    @Test
    void registersJwtServiceWhenEnabledAndConfigured() {
        assertNotNull(jwtService);
        String token = jwtService.createToken("alice");
        Claims claims = jwtService.parse(token);
        assertEquals("alice", claims.getSubject());
        assertEquals("project-framework", claims.getIssuer());
    }
}
