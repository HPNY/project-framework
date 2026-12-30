package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HashUtilsTest {

    @Test
    void standardDigestVectors() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                HashUtils.sha256Hex("abc"));
        assertEquals("ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a"
                        + "2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f",
                HashUtils.sha512Hex("abc"));
        assertEquals("66c7f0f462eeedd9d1f2d46bdc10e4e24167c4875cf2f7a2297da02b8f4ba8e0",
                HashUtils.sm3Hex("abc"));
    }

    @Test
    void hmacAndConstantTimeComparison() {
        assertEquals("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
                HashUtils.hmacSha256Hex("The quick brown fox jumps over the lazy dog", "key"));
        assertTrue(HashUtils.constantTimeEquals("abc123", "abc123"));
        assertFalse(HashUtils.constantTimeEquals("abc123", "abc124"));
        assertFalse(HashUtils.constantTimeEquals(null, null));
        assertFalse(HashUtils.constantTimeEquals("abc", null));
    }

    @Test
    void binaryOverloadsProduceTheSameDigestAsTextOverloads() {
        // 每个算法都必须有 byte[] 重载，且结果与 String 版一致
        assertEquals(HashUtils.sha256Hex("abc"), HashUtils.sha256Hex("abc".getBytes(StandardCharsets.UTF_8)));
        assertEquals(HashUtils.sha512Hex("abc"), HashUtils.sha512Hex("abc".getBytes(StandardCharsets.UTF_8)));
        assertEquals(HashUtils.sm3Hex("abc"), HashUtils.sm3Hex("abc".getBytes(StandardCharsets.UTF_8)));
        assertEquals(HashUtils.hmacSha256Hex("data", "key"),
                HashUtils.hmacSha256Hex("data".getBytes(StandardCharsets.UTF_8), "key".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void binaryOverloadHandlesBytesThatAreNotValidUtf8() {
        // 关键差异：byte[] 重载不需要把二进制绕成字符串，避免非法 UTF-8 被静默替换成 U+FFFD
        byte[] binary = {(byte) 0xFF, (byte) 0xFE, 0x00, 0x7F};
        String direct = HashUtils.sha256Hex(binary);
        String viaString = HashUtils.sha256Hex(new String(binary, StandardCharsets.UTF_8));
        assertNotEquals(direct, viaString, "二进制直接摘要不应等于先转字符串再摘要");
    }

    @Test
    void nullArgumentsAreRejectedWithNullPointerExceptionAcrossOverloads() {
        // null 语义统一为 JDK 惯例的 NullPointerException，不再出现 String 版 IAE / byte[] 版 NPE 的分裂
        assertThrows(NullPointerException.class, () -> HashUtils.sha256Hex((String) null));
        assertThrows(NullPointerException.class, () -> HashUtils.sha256Hex((byte[]) null));
        assertThrows(NullPointerException.class, () -> HashUtils.sha512Hex((String) null));
        assertThrows(NullPointerException.class, () -> HashUtils.sha512Hex((byte[]) null));
        assertThrows(NullPointerException.class, () -> HashUtils.sm3Hex((String) null));
        assertThrows(NullPointerException.class, () -> HashUtils.sm3Hex((byte[]) null));
        assertThrows(NullPointerException.class, () -> HashUtils.hmacSha256Hex("x", null));
        assertThrows(NullPointerException.class, () -> HashUtils.hmacSha256Hex(null, "k"));
        assertThrows(NullPointerException.class,
                () -> HashUtils.hmacSha256Hex("x".getBytes(StandardCharsets.UTF_8), null));
    }
}
