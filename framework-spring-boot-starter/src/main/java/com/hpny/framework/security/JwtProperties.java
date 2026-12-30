package com.hpny.framework.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * JWT 配置，前缀 {@code framework.jwt}。
 *
 * <p>默认禁用。启用时必须由环境变量或密钥管理系统提供至少 32 字节随机密钥的
 * Base64 编码，框架不提供任何默认密钥。签名密钥、加密密钥与第三方凭据必须分开。</p>
 */
@ConfigurationProperties(prefix = "framework.jwt")
public class JwtProperties {

    private boolean enabled = false;
    private String secret;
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

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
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
}
