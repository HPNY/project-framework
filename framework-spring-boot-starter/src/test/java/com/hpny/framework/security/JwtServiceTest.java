package com.hpny.framework.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static final String TEST_SECRET = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));

    private JwtProperties properties;
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        properties = new JwtProperties();
        properties.setEnabled(true);
        properties.setSecret(TEST_SECRET);
        properties.setIssuer("test-issuer");
        properties.setAudience("test-audience");
        properties.setExpiration(Duration.ofMinutes(30));
        properties.setClockSkew(Duration.ZERO);
        jwtService = new JwtService(properties);
    }

    @Test
    void issuesAndParsesTokenWithExpectedClaims() {
        Map<String, Object> extra = new HashMap<>();
        extra.put("tenant", "org-1");
        extra.put("roles", new String[]{"ADMIN"});
        extra.put("sub", "attacker-controlled");
        extra.put("exp", new Date(0));

        String token = jwtService.createToken("alice", extra);
        Claims claims = jwtService.parse(token);

        assertEquals("alice", claims.getSubject());
        assertEquals("test-issuer", claims.getIssuer());
        assertTrue(claims.getAudience().contains("test-audience"));
        assertNotNull(claims.getId());
        assertNotNull(claims.getIssuedAt());
        assertNotNull(claims.getExpiration());
        assertTrue(claims.getExpiration().after(claims.getIssuedAt()));
        assertEquals("org-1", claims.get("tenant"));
        assertEquals("alice", jwtService.getSubject(token));
        assertTrue(jwtService.validateToken(token, "alice"));
        assertFalse(jwtService.validateToken(token, "bob"));
    }

    @Test
    void tamperedAndMalformedTokensAreRejectedWith401() {
        String token = jwtService.createToken("alice");
        String tampered = token.substring(0, token.length() - 1)
                + (token.endsWith("a") ? "b" : "a");

        assertUnauthorized(() -> jwtService.parse(tampered));
        assertUnauthorized(() -> jwtService.parse("not-a-jwt"));
        assertUnauthorized(() -> jwtService.parse(""));
        assertFalse(jwtService.validateToken(null, "alice"));
        assertFalse(jwtService.validateToken(token, null));
        assertFalse(jwtService.validateToken("not-a-jwt", "alice"));
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        JwtProperties otherProps = new JwtProperties();
        otherProps.setEnabled(true);
        otherProps.setSecret(Base64.getEncoder().encodeToString(
                "fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.UTF_8)));
        otherProps.setIssuer("test-issuer");
        otherProps.setAudience("test-audience");
        String token = new JwtService(otherProps).createToken("alice");

        assertUnauthorized(() -> jwtService.parse(token));
    }

    @Test
    void expiredTokenAndMissingExpirationAreRejected() {
        SecretKey key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(TEST_SECRET));
        Date past = new Date(System.currentTimeMillis() - 120_000L);
        String expired = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer("test-issuer")
                .subject("alice")
                .audience().add("test-audience").and()
                .issuedAt(past)
                .notBefore(past)
                .expiration(new Date(System.currentTimeMillis() - 60_000L))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
        JwtTokenException expiredError = assertThrows(JwtTokenException.class, () -> jwtService.parse(expired));
        assertTrue(expiredError.getMessage().contains("过期"));

        String missingExpiration = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer("test-issuer")
                .subject("alice")
                .audience().add("test-audience").and()
                .issuedAt(past)
                .signWith(key, Jwts.SIG.HS256)
                .compact();
        assertUnauthorized(() -> jwtService.parse(missingExpiration));
    }

    @Test
    void issuerAndAudienceAreValidated() {
        SecretKey key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(TEST_SECRET));
        Date now = new Date();
        Date expires = new Date(now.getTime() + 60_000L);
        String wrongIssuer = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer("another-issuer")
                .subject("alice")
                .audience().add("test-audience").and()
                .issuedAt(now)
                .expiration(expires)
                .signWith(key, Jwts.SIG.HS256)
                .compact();
        String wrongAudience = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer("test-issuer")
                .subject("alice")
                .audience().add("another-audience").and()
                .issuedAt(now)
                .expiration(expires)
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        assertUnauthorized(() -> jwtService.parse(wrongIssuer));
        assertUnauthorized(() -> jwtService.parse(wrongAudience));
    }

    @Test
    void invalidConfigurationFailsFast() {
        JwtProperties missingSecret = new JwtProperties();
        missingSecret.setEnabled(true);
        assertThrows(IllegalStateException.class, () -> new JwtService(missingSecret));

        JwtProperties shortSecret = new JwtProperties();
        shortSecret.setEnabled(true);
        shortSecret.setSecret(Base64.getEncoder().encodeToString("too-short".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalStateException.class, () -> new JwtService(shortSecret));

        JwtProperties badBase64 = new JwtProperties();
        badBase64.setEnabled(true);
        badBase64.setSecret("not base64!@#");
        assertThrows(IllegalStateException.class, () -> new JwtService(badBase64));

        JwtProperties excessiveSkew = new JwtProperties();
        excessiveSkew.setEnabled(true);
        excessiveSkew.setSecret(TEST_SECRET);
        excessiveSkew.setClockSkew(Duration.ofMinutes(10));
        assertThrows(IllegalStateException.class, () -> new JwtService(excessiveSkew));
    }

    private void assertUnauthorized(Runnable action) {
        JwtTokenException ex = assertThrows(JwtTokenException.class, action::run);
        assertEquals(401, ex.getHttpStatus());
        assertEquals("10401", ex.getCode());
    }
}
