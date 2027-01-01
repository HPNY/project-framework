package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AesGcmUtilsTest {

    @Test
    void encryptThenDecryptRoundTripWithRandomIv() {
        byte[] key = AesGcmUtils.generateKey();
        byte[] plaintext = "敏感数据-机密-123".getBytes(StandardCharsets.UTF_8);

        byte[] first = AesGcmUtils.encrypt(plaintext, key);
        byte[] second = AesGcmUtils.encrypt(plaintext, key);

        assertEquals(32, key.length);
        assertFalse(Arrays.equals(first, second), "每次加密应使用不同随机 IV");
        assertArrayEquals(plaintext, AesGcmUtils.decrypt(first, key));
        assertArrayEquals(plaintext, AesGcmUtils.decrypt(second, key));
    }

    @Test
    void base64HelpersSupportUnicode() {
        byte[] key = AesGcmUtils.generateKey();
        String ciphertext = AesGcmUtils.encryptToBase64("敏感数据-机密", key);
        assertEquals("敏感数据-机密", AesGcmUtils.decryptFromBase64(ciphertext, key));
        assertNotEquals(ciphertext, AesGcmUtils.encryptToBase64("敏感数据-机密", key));
        assertThrows(SecurityException.class,
                () -> AesGcmUtils.decryptFromBase64("not-base64!", key));
    }

    @Test
    void tamperingAndWrongKeyAreDetected() {
        byte[] key = AesGcmUtils.generateKey();
        byte[] otherKey = AesGcmUtils.generateKey();
        byte[] plaintext = "integrity protected".getBytes(StandardCharsets.UTF_8);
        byte[] ciphertext = AesGcmUtils.encrypt(plaintext, key);

        assertThrows(SecurityException.class, () -> AesGcmUtils.decrypt(ciphertext, otherKey));

        byte[] tamperedBody = Arrays.copyOf(ciphertext, ciphertext.length);
        tamperedBody[tamperedBody.length - 1] ^= 0x01;
        assertThrows(SecurityException.class, () -> AesGcmUtils.decrypt(tamperedBody, key));

        byte[] tamperedIv = Arrays.copyOf(ciphertext, ciphertext.length);
        tamperedIv[0] ^= 0x01;
        assertThrows(SecurityException.class, () -> AesGcmUtils.decrypt(tamperedIv, key));

        assertThrows(SecurityException.class,
                () -> AesGcmUtils.decrypt(new byte[12], key));
        byte[] decoded = Base64.getDecoder().decode(Base64.getEncoder().encodeToString(ciphertext));
        assertTrue(decoded.length > 28);
    }

    @Test
    void invalidKeyLengthIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> AesGcmUtils.encrypt(new byte[]{1}, new byte[15]));
        assertThrows(IllegalArgumentException.class,
                () -> AesGcmUtils.decrypt(new byte[30], null));
    }

    @Test
    void supportsAllValidKeyLengthsAndEmptyPlaintext() {
        for (int keyLength : new int[]{16, 24, 32}) {
            byte[] key = new byte[keyLength];
            for (int i = 0; i < key.length; i++) {
                key[i] = (byte) (i + 1);
            }
            assertEquals("", AesGcmUtils.decryptFromBase64(AesGcmUtils.encryptToBase64("", key), key));
            assertArrayEquals(new byte[]{1, 2, 3},
                    AesGcmUtils.decrypt(AesGcmUtils.encrypt(new byte[]{1, 2, 3}, key), key));
        }
        assertThrows(NullPointerException.class, () -> AesGcmUtils.encryptToBase64(null, new byte[16]));
        assertThrows(SecurityException.class, () -> AesGcmUtils.decryptFromBase64(
                Base64.getEncoder().encodeToString(new byte[12]), new byte[16]));
    }
}
