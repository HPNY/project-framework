package com.hpny.framework.example;

import com.hpny.framework.security.JwtService;
import com.hpny.framework.test.JwtTestFactory;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 演示 {@link JwtTestFactory}：为测试生成随机密钥与可直接签发、校验令牌的 {@link JwtService}。
 */
class JwtTestFactoryDemoTest {

    @Test
    void createsServiceAndIssuesTokenForTest() {
        JwtService jwtService = JwtTestFactory.create();

        String token = jwtService.createToken("alice");
        Claims claims = jwtService.parse(token);

        assertEquals("alice", claims.getSubject());
    }
}
