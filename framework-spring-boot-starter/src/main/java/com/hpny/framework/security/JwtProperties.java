package com.hpny.framework.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * JWT 配置，前缀 {@code framework.jwt}。
 *
 * <p>默认禁用。启用时必须由环境变量或密钥管理系统提供至少 32 字节随机密钥的
 * Base64 编码，框架不提供任何默认密钥。签名密钥、加密密钥与第三方凭据必须分开。</p>
 */
@ConfigurationProperties(prefix = "framework.jwt")
public class JwtProperties {

    private boolean enabled = false;
    /** 当前签发密钥的标识，写入 JWT 头的 {@code kid}；默认 {@code primary}。 */
    private String kid = "primary";
    private String secret;
    /** 轮换期间仍可用于验签的旧密钥（仅验签，不再签发）。 */
    private List<PreviousKey> previousKeys = new ArrayList<>();
    private String issuer = "project-framework";
    private String audience = "web";
    private Duration expiration = Duration.ofHours(12);
    private Duration clockSkew = Duration.ofSeconds(30);

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getKid() {
        return kid;
    }

    public void setKid(String kid) {
        this.kid = kid;
    }

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public List<PreviousKey> getPreviousKeys() {
        return previousKeys;
    }

    public void setPreviousKeys(List<PreviousKey> previousKeys) {
        this.previousKeys = previousKeys;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public String getAudience() {
        return audience;
    }

    public void setAudience(String audience) {
        this.audience = audience;
    }

    public Duration getExpiration() {
        return expiration;
    }

    public void setExpiration(Duration expiration) {
        this.expiration = expiration;
    }

    public Duration getClockSkew() {
        return clockSkew;
    }

    public void setClockSkew(Duration clockSkew) {
        this.clockSkew = clockSkew;
    }

    /**
     * 轮换期间的旧密钥：保留旧 {@code kid} 与对应密钥，使旧令牌在有效期内仍能通过验签，
     * 直到超过令牌过期时间后从配置中移除。
     */
    public static class PreviousKey {
        private String kid;
        private String secret;

        public String getKid() {
            return kid;
        }

        public void setKid(String kid) {
            this.kid = kid;
        }

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }
    }
}
