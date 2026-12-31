package com.hpny.framework.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.JwtParserBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.io.DecodingException;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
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
 *
 * <p><b>密钥轮换</b>：签发的令牌头携带当前密钥标识 {@code kid}（{@code framework.jwt.kid}，
 * 默认 {@code primary}）；{@code framework.jwt.previous-keys} 中的旧密钥仅参与验签、不再签发。
 * 轮换时把旧密钥连同其 {@code kid} 加入 {@code previous-keys}、替换当前 {@code secret} 与 {@code kid}，
 * 旧令牌在过期前仍可通过验签，超过令牌有效期后从配置移除旧密钥即可。升级前签发的不带 {@code kid}
 * 的旧令牌会依次尝试当前密钥与 previous-keys，仍然有效。</p>
 */
public class JwtService {

    private static final Set<String> RESERVED_CLAIMS = Collections.unmodifiableSet(Stream.of(
            "iss", "sub", "aud", "exp", "nbf", "iat", "jti"
    ).collect(Collectors.toSet()));
    private static final long MAX_CLOCK_SKEW_SECONDS = 300L;

    private final SecretKey signingKey;
    private final String activeKid;
    private final Map<String, SecretKey> keysById;
    private final JwtProperties properties;
    private final JwtParser parser;
    private final List<JwtParser> fallbackParsers;

    public JwtService(JwtProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties 不能为 null");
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

        this.activeKid = requireKid(properties.getKid(), "framework.jwt.kid");
        this.signingKey = decodeSecret(properties.getSecret(), "framework.jwt.secret");
        Map<String, SecretKey> keys = new LinkedHashMap<>();
        keys.put(activeKid, signingKey);
        if (properties.getPreviousKeys() != null) {
            for (JwtProperties.PreviousKey previous : properties.getPreviousKeys()) {
                if (previous == null) {
                    throw new IllegalStateException("framework.jwt.previous-keys 不能包含空元素");
                }
                String kid = requireKid(previous.getKid(), "framework.jwt.previous-keys[].kid");
                if (keys.containsKey(kid)) {
                    throw new IllegalStateException("framework.jwt 密钥标识不能重复: " + kid);
                }
                keys.put(kid, decodeSecret(previous.getSecret(),
                        "framework.jwt.previous-keys[" + kid + "].secret"));
            }
        }
        this.keysById = Collections.unmodifiableMap(keys);

        JwtParserBuilder parserBuilder = Jwts.parser()
                .keyLocator(header -> {
                    Object kid = header.get("kid");
                    if (kid != null && StringUtils.hasText(kid.toString())) {
                        SecretKey key = keysById.get(kid.toString());
                        if (key == null) {
                            throw new UnsupportedJwtException("未知的密钥标识 kid=" + kid);
                        }
                        return key;
                    }
                    return signingKey;
                })
                .clockSkewSeconds(clockSkew.getSeconds())
                .requireIssuer(properties.getIssuer())
                .requireAudience(properties.getAudience())
                .sig().add(Jwts.SIG.HS256).and();
        this.parser = parserBuilder.build();

        List<JwtParser> fallback = new ArrayList<>();
        for (SecretKey key : keysById.values()) {
            JwtParserBuilder legacyBuilder = Jwts.parser()
                    .verifyWith(key)
                    .clockSkewSeconds(clockSkew.getSeconds())
                    .requireIssuer(properties.getIssuer())
                    .requireAudience(properties.getAudience())
                    .sig().add(Jwts.SIG.HS256).and();
            fallback.add(legacyBuilder.build());
        }
        this.fallbackParsers = Collections.unmodifiableList(fallback);
    }

    /** 当前签发密钥的 {@code kid}。 */
    public String getActiveKid() {
        return activeKid;
    }

    /** 当前可用于验签的密钥标识（当前密钥在前，其后是 previous-keys）。 */
    public Set<String> getKnownKeyIds() {
        return keysById.keySet();
    }

    public String createToken(String subject) {
        return createToken(subject, Collections.<String, Object>emptyMap());
    }

    /**
     * 签发访问令牌。自定义声明不能覆盖 iss/sub/aud/exp/nbf/iat/jti 等保留字段；
     * 令牌头写入当前 {@code kid}。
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

        JwtBuilder builder = Jwts.builder()
                .header().keyId(activeKid).and();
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
     *
     * <p>带 {@code kid} 的令牌只使用对应密钥验签（未知 kid 直接判无效）；不带 {@code kid} 的
     * 历史令牌会依次尝试当前密钥与 previous-keys，保证升级与轮换期间旧令牌仍可用。</p>
     */
    public Claims parse(String token) {
        if (!StringUtils.hasText(token)) {
            throw new JwtTokenException("登录凭证不能为空");
        }
        String trimmed = token.trim();
        try {
            Claims claims = parser.parseSignedClaims(trimmed).getPayload();
            validateRequiredClaims(claims);
            return claims;
        } catch (ExpiredJwtException ex) {
            throw new JwtTokenException("登录凭证已过期，请重新登录", ex);
        } catch (JwtException | IllegalArgumentException ex) {
            if (!headerHasKid(trimmed)) {
                return parseLegacyToken(trimmed, ex);
            }
            throw new JwtTokenException("登录凭证无效", ex);
        }
    }

    private Claims parseLegacyToken(String token, Throwable original) {
        for (JwtParser legacyParser : fallbackParsers) {
            try {
                Claims claims = legacyParser.parseSignedClaims(token).getPayload();
                validateRequiredClaims(claims);
                return claims;
            } catch (ExpiredJwtException ex) {
                throw new JwtTokenException("登录凭证已过期，请重新登录", ex);
            } catch (JwtTokenException ex) {
                throw ex;
            } catch (JwtException | IllegalArgumentException ignored) {
                // 尝试下一个密钥
            }
        }
        throw new JwtTokenException("登录凭证无效", original);
    }

    /** 仅用于判断是否为不带 kid 的历史令牌；不参与验签决策。 */
    private static boolean headerHasKid(String token) {
        int dot = token.indexOf('.');
        if (dot <= 0) {
            return false;
        }
        try {
            byte[] header = Base64.getUrlDecoder().decode(token.substring(0, dot));
            return new String(header, StandardCharsets.UTF_8).contains("\"kid\"");
        } catch (IllegalArgumentException ex) {
            return false;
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

    private static String requireKid(String kid, String name) {
        if (!StringUtils.hasText(kid)) {
            throw new IllegalStateException(name + " 不能为空");
        }
        if (kid.contains("\r") || kid.contains("\n")) {
            throw new IllegalStateException(name + " 不能包含换行符");
        }
        return kid.trim();
    }

    private static SecretKey decodeSecret(String secret, String name) {
        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException(name + " 必须配置（Base64）");
        }
        byte[] keyBytes;
        try {
            keyBytes = Decoders.BASE64.decode(secret.trim());
        } catch (DecodingException ex) {
            throw new IllegalStateException(name + " 必须是合法的 Base64 字符串", ex);
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException(name + " 解码后至少需要 32 字节随机密钥");
        }
        return Keys.hmacShaKeyFor(keyBytes);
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
