package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    void nullArgumentsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> HashUtils.sha256Hex((String) null));
        assertThrows(IllegalArgumentException.class, () -> HashUtils.hmacSha256Hex("x", null));
        assertThrows(NullPointerException.class, () -> HashUtils.sha256Hex((byte[]) null));
    }
}
