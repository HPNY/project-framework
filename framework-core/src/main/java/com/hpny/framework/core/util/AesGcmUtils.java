package com.hpny.framework.core.util;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;

/**
 * 认证加密工具：AES-GCM。
 *
 * <p>来源：Hemodialysis 中的 {@code SymmetricEncryptionUtils}。原实现使用
 * 硬编码密钥、固定 IV 与 AES/CBC/PKCS5Padding，存在密钥泄露、确定性密文和
 * 缺少完整性保护的问题。新实现要求调用方管理密钥，每次加密使用新的随机 IV，
 * 并将 IV 与认证标签一并编码；解密时同时验证密文完整性。</p>
 *
 * <p>密钥长度支持 16 / 24 / 32 字节（AES-128 / 192 / 256）。本工具只负责算法，
 * 不负责密钥存储、轮换与权限控制。</p>
 */
public final class AesGcmUtils {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int TAG_BYTES = TAG_BITS / 8;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private AesGcmUtils() {
    }

    /**
     * 生成随机 AES-256 密钥。
     */
    public static byte[] generateKey() {
        byte[] key = new byte[32];
        SECURE_RANDOM.nextBytes(key);
        return key;
    }

    /**
     * 加密，返回 {@code IV || ciphertext || tag}。
     */
    public static byte[] encrypt(byte[] plaintext, byte[] key) {
        Objects.requireNonNull(plaintext, "plaintext 不能为 null");
        validateKey(key);
        try {
            byte[] iv = new byte[IV_BYTES];
            SECURE_RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext);
            byte[] output = new byte[IV_BYTES + ciphertext.length];
            System.arraycopy(iv, 0, output, 0, IV_BYTES);
            System.arraycopy(ciphertext, 0, output, IV_BYTES, ciphertext.length);
            return output;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("AES-GCM 加密失败", ex);
        }
    }

    /**
     * 解密 {@code IV || ciphertext || tag}。
     *
     * @throws SecurityException 密文被篡改、密钥错误或格式无效
     */
    public static byte[] decrypt(byte[] ciphertextWithIv, byte[] key) {
        Objects.requireNonNull(ciphertextWithIv, "ciphertextWithIv 不能为 null");
        validateKey(key);
        if (ciphertextWithIv.length < IV_BYTES + TAG_BYTES) {
            throw new SecurityException("AES-GCM 解密失败：密文长度不合法");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(TAG_BITS, ciphertextWithIv, 0, IV_BYTES));
            return cipher.doFinal(ciphertextWithIv, IV_BYTES, ciphertextWithIv.length - IV_BYTES);
        } catch (AEADBadTagException ex) {
            throw new SecurityException("AES-GCM 解密失败：密文或密钥不正确", ex);
        } catch (GeneralSecurityException ex) {
            throw new SecurityException("AES-GCM 解密失败", ex);
        }
    }

    public static String encryptToBase64(String plaintext, byte[] key) {
        Objects.requireNonNull(plaintext, "plaintext 不能为 null");
        return Base64.getEncoder().encodeToString(encrypt(plaintext.getBytes(StandardCharsets.UTF_8), key));
    }

    public static String decryptFromBase64(String ciphertextBase64, byte[] key) {
        Objects.requireNonNull(ciphertextBase64, "ciphertextBase64 不能为 null");
        validateKey(key);
        byte[] payload;
        try {
            payload = Base64.getDecoder().decode(ciphertextBase64);
        } catch (IllegalArgumentException ex) {
            throw new SecurityException("AES-GCM 解密失败：Base64 编码不合法", ex);
        }
        return new String(decrypt(payload, key), StandardCharsets.UTF_8);
    }

    private static void validateKey(byte[] key) {
        if (key == null) {
            throw new IllegalArgumentException("key 不能为 null");
        }
        if (key.length != 16 && key.length != 24 && key.length != 32) {
            throw new IllegalArgumentException("AES 密钥长度必须为 16、24 或 32 字节");
        }
    }
}
