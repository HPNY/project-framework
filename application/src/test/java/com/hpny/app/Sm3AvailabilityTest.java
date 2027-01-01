package com.hpny.app;

import com.hpny.framework.core.util.HashUtils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证国密 SM3 在应用骨架中开箱可用：BouncyCastle 由 application/pom.xml 显式声明，
 * 因此复制基座后无需再自行引入即可调用 {@link HashUtils#sm3Hex(String)}。
 */
class Sm3AvailabilityTest {

    @Test
    void sm3MatchesKnownVectorWithoutExtraSetup() {
        // GB/T 32905-2016 标准向量："abc" 的 SM3 摘要
        assertEquals("66c7f0f462eeedd9d1f2d46bdc10e4e24167c4875cf2f7a2297da02b8f4ba8e0",
                HashUtils.sm3Hex("abc"));
    }

    @Test
    void sm3OfEmptyInputMatchesKnownVector() {
        assertEquals("1ab21d8355cfa17f8e61194831e81a8f22bec8c728fefb747ed035eb5082aa2b",
                HashUtils.sm3Hex(""));
    }

    @Test
    void bouncyCastleIsOnTheRuntimeClasspath() {
        assertTrue(classExists("org.bouncycastle.crypto.digests.SM3Digest"),
                "BouncyCastle 应在运行时类路径上，否则 SM3 会抛 NoClassDefFoundError");
    }

    private static boolean classExists(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (ClassNotFoundException ex) {
            return false;
        }
    }
}