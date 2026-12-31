package com.hpny.framework.test;

import com.hpny.framework.security.JwtProperties;
import com.hpny.framework.security.JwtService;
import com.hpny.framework.security.JwtTokenException;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtTestFactoryTest {

    @Test
    void randomSecretIsBase64Of32BytesAndUnique() {
        Set<String> secrets = new HashSet<>();
        for (int i = 0; i < 16; i++) {
            String secret = JwtTestFactory.randomSecret();
            assertEquals(32, Base64.getDecoder().decode(secret).length);
            assertTrue(secrets.add(secret), "每次生成的密钥必须不同");
        }
    }

    @Test
    void propertiesAreEnabledAndUseDefaultsApartFromSecret() {
        JwtProperties first = JwtTestFactory.properties();
        JwtProperties second = JwtTestFactory.properties();

        assertTrue(first.isEnabled());
        assertNotNull(first.getSecret());
        assertNotEquals(first.getSecret(), second.getSecret());
        assertEquals("project-framework", first.getIssuer());
        assertEquals("web", first.getAudience());
        assertNotNull(first.getExpiration());
        assertNotNull(first.getClockSkew());
    }

    @Test
    void createSignsTokensThatTheSameServiceParses() {
        JwtService jwtService = JwtTestFactory.create();

        String token = jwtService.createToken("alice");
        Claims claims = jwtService.parse(token);

        assertEquals("alice", claims.getSubject());
        assertEquals("project-framework", claims.getIssuer());
    }

    @Test
    void tokensFromAnotherFactoryAreRejected() {
        JwtService issuer = JwtTestFactory.create();
        JwtService other = JwtTestFactory.create();

        String token = issuer.createToken("alice");

        assertTrue(issuer.validateToken(token, "alice"));
        assertFalse(other.validateToken(token, "alice"));
        assertThrows(JwtTokenException.class, () -> other.parse(token));
    }
}
