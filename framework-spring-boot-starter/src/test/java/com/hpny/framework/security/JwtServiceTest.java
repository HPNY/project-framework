package com.hpny.framework.security;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static final String TEST_SECRET = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    private static final String OLD_SECRET = Base64.getEncoder().encodeToString(
            "fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.UTF_8));

    private JwtProperties properties;
    private JwtService jwtService;
    private Logger jwtLogger;
    private ListAppender<ILoggingEvent> logAppender;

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
        jwtLogger = (Logger) LoggerFactory.getLogger(JwtService.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        jwtLogger.setAdditive(false);
        jwtLogger.setLevel(Level.DEBUG);
        jwtLogger.addAppender(logAppender);
    }

    @AfterEach
    void detachLogAppender() {
        jwtLogger.detachAppender(logAppender);
        logAppender.stop();
        jwtLogger.setAdditive(true);
        jwtLogger.setLevel(null);
        logAppender.list.clear();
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
        assertUnauthorized(() -> jwtService.parse(tamperSignature(token)));
        assertUnauthorized(() -> jwtService.parse("not-a-jwt"));
        assertUnauthorized(() -> jwtService.parse(""));
        assertFalse(jwtService.validateToken(null, "alice"));
        assertFalse(jwtService.validateToken(token, null));
        assertFalse(jwtService.validateToken("not-a-jwt", "alice"));
    }

    @Test
    void tamperingPayloadIsRejected() {
        // 更贴近真实攻击：签名段不动，直接改 payload。
        String token = jwtService.createToken("alice");
        assertUnauthorized(() -> jwtService.parse(tamperPayload(token)));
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

    @Test
    void tokenHeaderCarriesActiveKid() {
        String token = jwtService.createToken("alice");

        SecretKey key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(TEST_SECRET));
        String kid = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getHeader().getKeyId();

        assertEquals("primary", kid);
        assertEquals("primary", jwtService.getActiveKid());
        assertEquals(Set.of("primary"), jwtService.getKnownKeyIds());
    }

    @Test
    void keyRotationKeepsOldTokensValidDuringGracePeriod() {
        JwtService oldService = new JwtService(propertiesWith("old-key", OLD_SECRET, Collections.emptyList()));
        String oldKidToken = oldService.createToken("alice");

        JwtProperties rotatedProps = propertiesWith("new-key", TEST_SECRET,
                Collections.singletonList(previousKey("old-key", OLD_SECRET)));
        JwtService rotated = new JwtService(rotatedProps);

        String newToken = rotated.createToken("bob");
        assertEquals("new-key", rotated.getActiveKid());
        assertEquals(Set.of("new-key", "old-key"), rotated.getKnownKeyIds());
        assertEquals("alice", rotated.parse(oldKidToken).getSubject());
        assertEquals("bob", rotated.parse(newToken).getSubject());

        SecretKey newKey = Keys.hmacShaKeyFor(Base64.getDecoder().decode(TEST_SECRET));
        String newKid = Jwts.parser().verifyWith(newKey).build().parseSignedClaims(newToken)
                .getHeader().getKeyId();
        assertEquals("new-key", newKid);

        rotatedProps.setPreviousKeys(Collections.emptyList());
        JwtService afterGrace = new JwtService(rotatedProps);
        assertUnauthorized(() -> afterGrace.parse(oldKidToken));
        assertEquals("bob", afterGrace.parse(newToken).getSubject());
    }

    @Test
    void legacyTokensWithoutKidStillVerifyWithPreviousKeys() {
        SecretKey oldKey = Keys.hmacShaKeyFor(Base64.getDecoder().decode(OLD_SECRET));
        Date now = new Date();
        String legacyToken = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer("test-issuer")
                .subject("legacy")
                .audience().add("test-audience").and()
                .issuedAt(now)
                .notBefore(now)
                .expiration(new Date(now.getTime() + 60_000L))
                .signWith(oldKey, Jwts.SIG.HS256)
                .compact();

        JwtService rotated = new JwtService(propertiesWith("new-key", TEST_SECRET,
                Collections.singletonList(previousKey("old-key", OLD_SECRET))));

        assertEquals("legacy", rotated.parse(legacyToken).getSubject());
        assertUnauthorized(() -> jwtService.parse(legacyToken));
    }

    @Test
    void unknownKidIsRejectedEvenWhenSignatureMatchesActiveKey() {
        SecretKey activeKey = Keys.hmacShaKeyFor(Base64.getDecoder().decode(TEST_SECRET));
        Date now = new Date();
        String tokenWithUnknownKid = Jwts.builder()
                .header().keyId("unknown-kid").and()
                .id(UUID.randomUUID().toString())
                .issuer("test-issuer")
                .subject("alice")
                .audience().add("test-audience").and()
                .issuedAt(now)
                .expiration(new Date(now.getTime() + 60_000L))
                .signWith(activeKey, Jwts.SIG.HS256)
                .compact();

        assertUnauthorized(() -> jwtService.parse(tokenWithUnknownKid));
    }

    @Test
    void invalidRotationConfigurationFailsFast() {
        assertThrows(IllegalStateException.class, () -> new JwtService(propertiesWith(" ", TEST_SECRET,
                Collections.emptyList())));
        assertThrows(IllegalStateException.class, () -> new JwtService(propertiesWith("primary", TEST_SECRET,
                Collections.singletonList(previousKey("primary", OLD_SECRET)))));
        assertThrows(IllegalStateException.class, () -> new JwtService(propertiesWith("new-key", TEST_SECRET,
                java.util.Arrays.asList(previousKey("old", OLD_SECRET), previousKey("old", OLD_SECRET)))));
        assertThrows(IllegalStateException.class, () -> new JwtService(propertiesWith("new-key", TEST_SECRET,
                Collections.singletonList(previousKey("old", "c2hvcnQ=")))));
    }

    @Test
    void constructorRejectsInvalidIssuerAudienceExpirationSkewAndPreviousKeys() {
        JwtProperties blankIssuer = propertiesWith("primary", TEST_SECRET, Collections.emptyList());
        blankIssuer.setIssuer("  ");
        assertThrows(IllegalStateException.class, () -> new JwtService(blankIssuer));

        JwtProperties blankAudience = propertiesWith("primary", TEST_SECRET, Collections.emptyList());
        blankAudience.setAudience("");
        assertThrows(IllegalStateException.class, () -> new JwtService(blankAudience));

        JwtProperties zeroExpiration = propertiesWith("primary", TEST_SECRET, Collections.emptyList());
        zeroExpiration.setExpiration(Duration.ZERO);
        assertThrows(IllegalStateException.class, () -> new JwtService(zeroExpiration));

        JwtProperties negativeExpiration = propertiesWith("primary", TEST_SECRET, Collections.emptyList());
        negativeExpiration.setExpiration(Duration.ofSeconds(-1));
        assertThrows(IllegalStateException.class, () -> new JwtService(negativeExpiration));

        JwtProperties nullExpiration = propertiesWith("primary", TEST_SECRET, Collections.emptyList());
        nullExpiration.setExpiration(null);
        assertThrows(IllegalStateException.class, () -> new JwtService(nullExpiration));

        JwtProperties negativeSkew = propertiesWith("primary", TEST_SECRET, Collections.emptyList());
        negativeSkew.setClockSkew(Duration.ofMillis(-1));
        assertThrows(IllegalStateException.class, () -> new JwtService(negativeSkew));

        JwtProperties nullSkew = propertiesWith("primary", TEST_SECRET, Collections.emptyList());
        nullSkew.setClockSkew(null);
        assertThrows(IllegalStateException.class, () -> new JwtService(nullSkew));

        assertThrows(IllegalStateException.class, () -> new JwtService(
                propertiesWith("bad\nkid", TEST_SECRET, Collections.emptyList())));
        assertThrows(IllegalStateException.class, () -> new JwtService(
                propertiesWith("new-key", TEST_SECRET,
                        Collections.<JwtProperties.PreviousKey>singletonList(null))));
    }

    @Test
    void createTokenRejectsBlankSubjectAndIgnoresNullOrBlankCustomClaimKeys() {
        assertThrows(IllegalArgumentException.class, () -> jwtService.createToken("  "));
        assertThrows(IllegalArgumentException.class, () -> jwtService.createToken(null));

        Map<String, Object> extra = new HashMap<>();
        extra.put(null, "ignored-null-key");
        extra.put("  ", "ignored-blank-key");
        extra.put("Tenant", "org-2");
        extra.put("SUB", "attacker");
        extra.put("nullValue", null);

        Claims claims = jwtService.parse(jwtService.createToken("alice", extra));

        assertEquals("alice", claims.getSubject());
        assertEquals("org-2", claims.get("Tenant"));
        assertFalse(claims.containsKey("  "));
        assertFalse(claims.containsKey("SUB"));
        assertFalse(claims.containsKey("nullValue"));
    }

    @Test
    void missingRequiredClaimsAreRejected() {
        SecretKey key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(TEST_SECRET));
        Date now = new Date();
        Date expires = new Date(now.getTime() + 60_000L);

        String missingSubject = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer("test-issuer")
                .audience().add("test-audience").and()
                .issuedAt(now).expiration(expires)
                .signWith(key, Jwts.SIG.HS256).compact();
        String missingJti = Jwts.builder()
                .issuer("test-issuer").subject("alice")
                .audience().add("test-audience").and()
                .issuedAt(now).expiration(expires)
                .signWith(key, Jwts.SIG.HS256).compact();
        String missingIat = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer("test-issuer").subject("alice")
                .audience().add("test-audience").and()
                .expiration(expires)
                .signWith(key, Jwts.SIG.HS256).compact();

        assertUnauthorized(() -> jwtService.parse(missingSubject));
        assertUnauthorized(() -> jwtService.parse(missingJti));
        assertUnauthorized(() -> jwtService.parse(missingIat));
    }

    @Test
    void debugLogsExpiredTokenDiagnosticsWithoutTokenOrClaims() throws Exception {
        String expired = expiredTokenWithKid("primary", "alice-secret-subject");

        JwtTokenException error = assertThrows(JwtTokenException.class, () -> jwtService.parse(expired));
        assertTrue(error.getMessage().contains("过期"));
        assertEquals(401, error.getHttpStatus());
        assertEquals("10401", error.getCode());

        String log = singleDebugLog();
        assertTrue(log.startsWith("jwt_validation_failed "), log);
        assertTrue(log.contains("reason=expired"), log);
        assertTrue(log.contains("kid=primary"), log);
        assertTrue(log.contains("fingerprint=" + fingerprintOf(expired)), log);
        assertNoTokenLeak(log, expired, "alice-secret-subject");
    }

    @Test
    void debugLogsBadSignatureDiagnostics() throws Exception {
        String token = jwtService.createToken("alice-secret-subject");
        String tampered = tamperSignature(token);
        assertUnauthorized(() -> jwtService.parse(tampered));

        String log = singleDebugLog();
        assertTrue(log.contains("reason=bad-signature"), log);
        assertTrue(log.contains("kid=primary"), log);
        assertTrue(log.contains("fingerprint=" + fingerprintOf(tampered)), log);
        assertNoTokenLeak(log, tampered, "alice-secret-subject");

        clearLogs();
        String otherKeyToken = new JwtService(propertiesWith("primary", OLD_SECRET, Collections.emptyList()))
                .createToken("alice-secret-subject");
        assertUnauthorized(() -> jwtService.parse(otherKeyToken));

        String otherKeyLog = singleDebugLog();
        assertTrue(otherKeyLog.contains("reason=bad-signature"), otherKeyLog);
        assertTrue(otherKeyLog.contains("kid=primary"), otherKeyLog);
        assertTrue(otherKeyLog.contains("fingerprint=" + fingerprintOf(otherKeyToken)), otherKeyLog);
        assertNoTokenLeak(otherKeyLog, otherKeyToken, "alice-secret-subject");
    }

    @Test
    void debugLogsMalformedAndMissingTokenDiagnostics() throws Exception {
        String malformed = "not-a-jwt";
        assertUnauthorized(() -> jwtService.parse(malformed));

        String log = singleDebugLog();
        assertTrue(log.contains("reason=malformed"), log);
        assertTrue(log.contains("kid=-"), log);
        assertTrue(log.contains("fingerprint=" + fingerprintOf(malformed)), log);
        assertNoTokenLeak(log, malformed);

        clearLogs();
        assertUnauthorized(() -> jwtService.parse("   "));

        String missingLog = singleDebugLog();
        assertTrue(missingLog.contains("reason=missing-token"), missingLog);
        assertTrue(missingLog.contains("kid=-"), missingLog);
        assertTrue(missingLog.contains("fingerprint=-"), missingLog);
        assertFalse(missingLog.contains("   "), missingLog);
    }

    @Test
    void debugLogsUnknownKidDiagnosticsWithSanitizedKid() throws Exception {
        String unknownKidToken = tokenWithHeaderKid("unknown-kid");
        assertUnauthorized(() -> jwtService.parse(unknownKidToken));

        String log = singleDebugLog();
        assertTrue(log.contains("reason=unsupported"), log);
        assertTrue(log.contains("kid=unknown-kid "), log);
        assertTrue(log.contains("fingerprint=" + fingerprintOf(unknownKidToken)), log);
        assertNoTokenLeak(log, unknownKidToken);

        clearLogs();
        String hostileKid = "evil\r\nforged=1 " + "x".repeat(80);
        String hostileToken = tokenWithHeaderKid(hostileKid);
        assertUnauthorized(() -> jwtService.parse(hostileToken));

        String hostileLog = singleDebugLog();
        assertTrue(hostileLog.contains("reason=unsupported"), hostileLog);
        assertFalse(hostileLog.contains("\r"), hostileLog);
        assertFalse(hostileLog.contains("\n"), hostileLog);
        String expectedKid = "kid=" + ("evil__forged_1_" + "x".repeat(80)).substring(0, 64);
        assertTrue(hostileLog.contains(expectedKid), hostileLog);
        assertFalse(hostileLog.contains("x".repeat(65)), hostileLog);
        assertTrue(hostileLog.contains("fingerprint=" + fingerprintOf(hostileToken)), hostileLog);
        assertNoTokenLeak(hostileLog, hostileToken);

        clearLogs();
        String brokenHeaderToken = tokenWithRawHeader("not-json");
        assertUnauthorized(() -> jwtService.parse(brokenHeaderToken));

        String brokenHeaderLog = singleDebugLog();
        assertTrue(brokenHeaderLog.startsWith("jwt_validation_failed "), brokenHeaderLog);
        assertTrue(brokenHeaderLog.contains("kid=-"), brokenHeaderLog);
        assertTrue(brokenHeaderLog.contains("fingerprint=" + fingerprintOf(brokenHeaderToken)), brokenHeaderLog);
        assertNoTokenLeak(brokenHeaderLog, brokenHeaderToken);
    }

    @Test
    void debugLogsMissingClaimAndInvalidClaimReasons() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(TEST_SECRET));
        Date now = new Date();
        Date expires = new Date(now.getTime() + 60_000L);

        String missingSubject = Jwts.builder()
                .header().keyId("primary").and()
                .id(UUID.randomUUID().toString())
                .issuer("test-issuer")
                .audience().add("test-audience").and()
                .issuedAt(now).expiration(expires)
                .signWith(key, Jwts.SIG.HS256).compact();
        assertUnauthorized(() -> jwtService.parse(missingSubject));

        String missingClaimLog = singleDebugLog();
        assertTrue(missingClaimLog.contains("reason=missing-claim"), missingClaimLog);
        assertTrue(missingClaimLog.contains("kid=primary"), missingClaimLog);
        assertTrue(missingClaimLog.contains("fingerprint=" + fingerprintOf(missingSubject)), missingClaimLog);
        assertNoTokenLeak(missingClaimLog, missingSubject);

        clearLogs();
        String missingAudience = Jwts.builder()
                .header().keyId("primary").and()
                .id(UUID.randomUUID().toString())
                .issuer("test-issuer")
                .subject("alice-secret-subject")
                .issuedAt(now).expiration(expires)
                .signWith(key, Jwts.SIG.HS256).compact();
        assertUnauthorized(() -> jwtService.parse(missingAudience));

        String missingAudienceLog = singleDebugLog();
        assertTrue(missingAudienceLog.contains("reason=missing-claim"), missingAudienceLog);
        assertTrue(missingAudienceLog.contains("kid=primary"), missingAudienceLog);
        assertTrue(missingAudienceLog.contains("fingerprint=" + fingerprintOf(missingAudience)), missingAudienceLog);
        assertNoTokenLeak(missingAudienceLog, missingAudience, "alice-secret-subject");

        clearLogs();
        String wrongIssuer = Jwts.builder()
                .header().keyId("primary").and()
                .id(UUID.randomUUID().toString())
                .issuer("another-issuer")
                .subject("alice-secret-subject")
                .audience().add("test-audience").and()
                .issuedAt(now).expiration(expires)
                .signWith(key, Jwts.SIG.HS256).compact();
        assertUnauthorized(() -> jwtService.parse(wrongIssuer));

        String invalidLog = singleDebugLog();
        assertTrue(invalidLog.contains("reason=invalid"), invalidLog);
        assertTrue(invalidLog.contains("kid=primary"), invalidLog);
        assertTrue(invalidLog.contains("fingerprint=" + fingerprintOf(wrongIssuer)), invalidLog);
        assertNoTokenLeak(invalidLog, wrongIssuer, "alice-secret-subject");
    }

    @Test
    void successfulValidationAndDisabledDebugDoNotEmitFailureLogs() throws Exception {
        String token = jwtService.createToken("alice");
        assertEquals("alice", jwtService.parse(token).getSubject());
        assertFalse(jwtService.validateToken(token, "bob"));
        assertTrue(logAppender.list.isEmpty(), "成功路径不记录失败诊断日志");

        jwtLogger.setLevel(Level.INFO);
        String tampered = tamperSignature(token);
        assertUnauthorized(() -> jwtService.parse(tampered));
        assertUnauthorized(() -> jwtService.parse("not-a-jwt"));
        assertUnauthorized(() -> jwtService.parse(expiredTokenWithKid("primary", "alice")));
        String unknownKidToken = tokenWithHeaderKid("unknown-kid");
        assertUnauthorized(() -> jwtService.parse(unknownKidToken));
        assertTrue(logAppender.list.isEmpty(), "DEBUG 关闭时不记录 jwt 诊断日志");

        jwtLogger.setLevel(Level.TRACE);
        assertUnauthorized(() -> jwtService.parse(tampered));
        String log = singleDebugLog();
        assertTrue(log.contains("reason=bad-signature"), log);
        assertTrue(log.contains("fingerprint=" + fingerprintOf(tampered)), log);
        assertNoTokenLeak(log, tampered);
    }

    private void clearLogs() {
        logAppender.list.clear();
    }

    private String singleDebugLog() {
        assertEquals(1, logAppender.list.size());
        ILoggingEvent event = logAppender.list.get(0);
        assertEquals(Level.DEBUG, event.getLevel());
        return event.getFormattedMessage();
    }

    private static String fingerprintOf(String token) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest).substring(0, 12);
    }

    private static void assertNoTokenLeak(String log, String token, String... claimValues) {
        assertFalse(log.contains(token), "日志不得包含完整 token");
        for (String segment : token.split("[.]")) {
            if (segment.length() >= 8) {
                assertFalse(log.contains(segment), "日志不得包含 token 片段");
            }
        }
        for (String claimValue : claimValues) {
            assertFalse(log.contains(claimValue), "日志不得包含 claim 内容");
        }
    }

    private String expiredTokenWithKid(String kid, String subject) {
        SecretKey key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(TEST_SECRET));
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .header().keyId(kid).and()
                .id(UUID.randomUUID().toString())
                .issuer("test-issuer")
                .subject(subject)
                .audience().add("test-audience").and()
                .issuedAt(new Date(now - 120_000L))
                .notBefore(new Date(now - 120_000L))
                .expiration(new Date(now - 60_000L))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    private String tokenWithRawHeader(String headerJson) {
        String validToken = jwtService.createToken("alice-secret-subject");
        String rest = validToken.substring(validToken.indexOf('.') + 1);
        String encodedHeader = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(headerJson.getBytes(StandardCharsets.UTF_8));
        return encodedHeader + "." + rest;
    }

    private String tokenWithHeaderKid(String kid) throws Exception {
        Map<String, Object> header = new HashMap<>();
        header.put("alg", "HS256");
        header.put("kid", kid);
        String headerJson = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(header);
        return tokenWithRawHeader(headerJson);
    }

    private JwtProperties propertiesWith(String kid, String secret, java.util.List<JwtProperties.PreviousKey> previous) {
        JwtProperties props = new JwtProperties();
        props.setEnabled(true);
        props.setKid(kid);
        props.setSecret(secret);
        props.setIssuer("test-issuer");
        props.setAudience("test-audience");
        props.setExpiration(Duration.ofMinutes(30));
        props.setClockSkew(Duration.ZERO);
        props.setPreviousKeys(previous);
        return props;
    }

    private JwtProperties.PreviousKey previousKey(String kid, String secret) {
        JwtProperties.PreviousKey previous = new JwtProperties.PreviousKey();
        previous.setKid(kid);
        previous.setSecret(secret);
        return previous;
    }

    /**
     * 篡改签名段的第一个字符。
     *
     * <p><b>不能改签名的最后一个字符</b>：HS256 签名是 32 字节，Base64URL 编码后 43 个字符；
     * 末字符只承载 4 个有效位，其余 2 位是必须为零的填充位，而解码器会忽略填充位。
     * 实测签名末字符只会落在 {@code {0,4,8,A,E,I,M,Q,U,Y,c,g,k,o,s,w}} 这 16 个值上；
     * 当末字符是 {@code 'Y'}（高 4 位 = 0110）时，把它替换成同样高 4 位为 0110 的
     * {@code 'a'}，解出的 MAC 完全相同、令牌依然有效——实测命中率 1/16（约 5.7%），
     * 原实现因此会间歇性失败。改签名段首字符（承载完整 6 位）则 5000 次实测零碰撞。</p>
     */
    private static String tamperSignature(String token) {
        int signatureStart = token.lastIndexOf('.') + 1;
        char original = token.charAt(signatureStart);
        char replacement = original == 'A' ? 'B' : 'A';
        return token.substring(0, signatureStart) + replacement + token.substring(signatureStart + 1);
    }

    /** 篡改 payload 段的第一个字符（仍为合法 Base64URL，但内容不同）。 */
    private static String tamperPayload(String token) {
        int payloadStart = token.indexOf('.') + 1;
        char original = token.charAt(payloadStart);
        char replacement = original == 'A' ? 'B' : 'A';
        return token.substring(0, payloadStart) + replacement + token.substring(payloadStart + 1);
    }

    private void assertUnauthorized(Runnable action) {
        JwtTokenException ex = assertThrows(JwtTokenException.class, action::run);
        assertEquals(401, ex.getHttpStatus());
        assertEquals("10401", ex.getCode());
    }
}
