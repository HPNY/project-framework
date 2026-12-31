package com.hpny.framework.test;

import com.hpny.framework.security.JwtProperties;
import com.hpny.framework.security.JwtService;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * 为单元测试与集成测试提供 JWT 的测试工厂。
 *
 * <p>每次调用都生成新的 32 字节随机密钥，避免在测试源码中硬编码固定密钥。生成的
 * {@link JwtProperties} 使用框架默认的签发者、受众、过期时间与时钟偏差，只替换密钥并启用开关。</p>
 *
 * <pre>{@code
 * JwtService jwtService = JwtTestFactory.create();
 * String token = jwtService.createToken("alice");
 * }</pre>
 *
 * <p>需要把密钥注入 Spring 上下文时，请先取一次 {@link #randomSecret()} 保存到变量再交给
 * {@code @DynamicPropertySource}，不要直接在 supplier 中反复调用，否则每次取到的值都不同。</p>
 */
public final class JwtTestFactory {

    private static final int SECRET_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private JwtTestFactory() {
    }

    /**
     * 生成一段 Base64 编码的 32 字节随机 HS256 密钥。
     */
    public static String randomSecret() {
        byte[] secret = new byte[SECRET_BYTES];
        RANDOM.nextBytes(secret);
        return Base64.getEncoder().encodeToString(secret);
    }

    /**
     * 返回一份可直接交给 {@link JwtService} 的测试配置：已启用、随机密钥，其余为框架默认值。
     */
    public static JwtProperties properties() {
        JwtProperties properties = new JwtProperties();
        properties.setEnabled(true);
        properties.setSecret(randomSecret());
        return properties;
    }

    /**
     * 用随机密钥创建一个 {@link JwtService}。
     */
    public static JwtService create() {
        return new JwtService(properties());
    }
}
