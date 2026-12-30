package com.hpny.framework.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.JwtParserBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.DecodingException;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * JWT 签发与校验服务（HS256）。
 *
 * <p>密钥来自配置而非源码硬编码；强制校验签名算法、签发者、受众、过期时间与必要声明；
 * 过期与非法凭证统一映射为 401。本服务是<b>无状态</b>的，不包含登录、刷新令牌、
 * 主动吊销和权限校验；需要“退出即失效”时，应结合 Redis 等存储实现 jti 黑名单，
 * 并在过滤器链或 Spring Security 中统一鉴权。</p>
 */
public class JwtService {

    private static final Set<String> RESERVED_CLAIMS = Collections.unmodifiableSet(Stream.of(
            "iss", "sub", "aud", "exp", "nbf", "iat", "jti"
    ).collect(Collectors.toSet()));
    private static final long MAX_CLOCK_SKEW_SECONDS = 300L;

    private final SecretKey signingKey;
    private final JwtProperties properties;
    private final JwtParser parser;

    public JwtService(JwtProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties 不能为 null");
        if (!StringUtils.hasText(properties.getSecret())) {
            throw new IllegalStateException("framework.jwt.enabled=true 时必须配置 framework.jwt.secret（Base64）");
        }
        if (!StringUtils.hasText(properties.getIssuer())) {
            throw new IllegalStateException("framework.jwt.issuer 不能为空");
        }
        if (!StringUtils.hasText(properties.getAudience())) {
            throw new IllegalStateException("framework.jwt.audience 不能为空");
        }
        Duration expiration = properties.getExpiration();
        if (expiration == null || expiration.isZero() || expiration.isNegative()) {
            throw new IllegalStateException("framework.jwt.expiration 必须为正数");
        }
        Duration clockSkew = properties.getClockSkew();
        if (clockSkew == null || clockSkew.isNegative()
                || clockSkew.getSeconds() > MAX_CLOCK_SKEW_SECONDS) {
            throw new IllegalStateException("framework.jwt.clock-skew 必须在 0 到 300 秒之间");
        }

        byte[] keyBytes;
        try {
            keyBytes = Decoders.BASE64.decode(properties.getSecret().trim());
        } catch (DecodingException ex) {
            throw new IllegalStateException("framework.jwt.secret 必须是合法的 Base64 字符串", ex);
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException("framework.jwt.secret 解码后至少需要 32 字节随机密钥");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);

        JwtParserBuilder parserBuilder = Jwts.parser()
                .verifyWith(signingKey)
                .clockSkewSeconds(clockSkew.getSeconds())
                .requireIssuer(properties.getIssuer())
                .requireAudience(properties.getAudience())
                .sig().add(Jwts.SIG.HS256).and();
        this.parser = parserBuilder.build();
    }

    public String createToken(String subject) {
        return createToken(subject, Collections.<String, Object>emptyMap());
    }

    /**
     * 签发访问令牌。自定义声明不能覆盖 iss/sub/aud/exp/nbf/iat/jti 等保留字段。
     *
     * @param subject    用户唯一标识，不能为空白
     * @param extraClaims 业务声明，可为 null
     */
    public String createToken(String subject, Map<String, ?> extraClaims) {
        if (!StringUtils.hasText(subject)) {
            throw new IllegalArgumentException("subject 不能为空");
        }
        Map<String, Object> customClaims = sanitizeExtraClaims(extraClaims);
        Date now = new Date();
        Date expiresAt = new Date(now.getTime() + properties.getExpiration().toMillis());

        JwtBuilder builder = Jwts.builder();
        if (!customClaims.isEmpty()) {
            builder.addClaims(customClaims);
        }
        return builder
                .id(UUID.randomUUID().toString())
                .issuer(properties.getIssuer())
                .subject(subject)
                .audience().add(properties.getAudience()).and()
                .issuedAt(now)
                .notBefore(now)
                .expiration(expiresAt)
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    /**
     * 校验并解析令牌；无效、缺少必要声明或已过期时抛出 {@link JwtTokenException}。
     */
    public Claims parse(String token) {
        if (!StringUtils.hasText(token)) {
            throw new JwtTokenException("登录凭证不能为空");
        }
        try {
            Claims claims = parser.parseSignedClaims(token.trim()).getPayload();
            validateRequiredClaims(claims);
            return claims;
        } catch (ExpiredJwtException ex) {
            throw new JwtTokenException("登录凭证已过期，请重新登录", ex);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new JwtTokenException("登录凭证无效", ex);
        }
    }

    public String getSubject(String token) {
        return parse(token).getSubject();
    }

    /**
     * 校验令牌有效且 subject 与期望值一致；任何失败均返回 false，不抛异常。
     */
    public boolean validateToken(String token, String expectedSubject) {
        if (!StringUtils.hasText(token) || !StringUtils.hasText(expectedSubject)) {
            return false;
        }
        try {
            return expectedSubject.equals(parse(token).getSubject());
        } catch (JwtTokenException ex) {
            return false;
        }
    }

    private Map<String, Object> sanitizeExtraClaims(Map<String, ?> extraClaims) {
        if (extraClaims == null || extraClaims.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, ?> entry : extraClaims.entrySet()) {
            String key = entry.getKey();
            if (!StringUtils.hasText(key) || entry.getValue() == null) {
                continue;
            }
            if (!RESERVED_CLAIMS.contains(key.toLowerCase(Locale.ROOT))) {
                result.put(key, entry.getValue());
            }
        }
        return result;
    }

    private void validateRequiredClaims(Claims claims) {
        if (!StringUtils.hasText(claims.getSubject())) {
            throw new JwtTokenException("登录凭证缺少 subject");
        }
        if (!StringUtils.hasText(claims.getId())) {
            throw new JwtTokenException("登录凭证缺少 jti");
        }
        if (claims.getIssuedAt() == null) {
            throw new JwtTokenException("登录凭证缺少 iat");
        }
        if (claims.getExpiration() == null) {
            throw new JwtTokenException("登录凭证缺少 exp");
        }
        if (claims.getAudience() == null || claims.getAudience().isEmpty()) {
            throw new JwtTokenException("登录凭证缺少 aud");
        }
    }
}
