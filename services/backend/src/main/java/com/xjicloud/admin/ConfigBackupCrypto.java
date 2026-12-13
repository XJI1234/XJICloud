package com.xjicloud.admin;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** Authenticated, versioned envelope for administrator configuration backups. */
@Component
public class ConfigBackupCrypto {
    private static final byte[] MAGIC = "XJICFG01".getBytes(StandardCharsets.US_ASCII);
    private static final int SALT_LENGTH = 16;
    private static final int NONCE_LENGTH = 12;
    private static final int HEADER_LENGTH = MAGIC.length + SALT_LENGTH + NONCE_LENGTH;
    private static final int TAG_LENGTH = 16;
    private static final int MAX_PLAINTEXT_LENGTH = 8 * 1024 * 1024;
    private static final int ITERATIONS = 310_000;
    private final SecureRandom random = new SecureRandom();

    public byte[] encrypt(byte[] plaintext, char[] password) {
        requirePassword(password);
        if (plaintext == null || plaintext.length > MAX_PLAINTEXT_LENGTH) {
            throw new IllegalArgumentException("配置备份内容过大或为空");
        }
        byte[] salt = new byte[SALT_LENGTH];
        byte[] nonce = new byte[NONCE_LENGTH];
        random.nextBytes(salt);
        random.nextBytes(nonce);
        byte[] header = ByteBuffer.allocate(HEADER_LENGTH).put(MAGIC).put(salt).put(nonce).array();
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(header);
            byte[] ciphertext = cipher.doFinal(plaintext);
            return ByteBuffer.allocate(header.length + ciphertext.length).put(header).put(ciphertext).array();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("无法加密配置备份", ex);
        }
    }

    public byte[] decrypt(byte[] envelope, char[] password) {
        requirePassword(password);
        if (envelope == null || envelope.length < HEADER_LENGTH + TAG_LENGTH
                || envelope.length > HEADER_LENGTH + MAX_PLAINTEXT_LENGTH + TAG_LENGTH
                || !Arrays.equals(MAGIC, Arrays.copyOf(envelope, MAGIC.length))) {
            throw new IllegalArgumentException("备份格式无效或不受支持");
        }
        byte[] salt = Arrays.copyOfRange(envelope, MAGIC.length, MAGIC.length + SALT_LENGTH);
        byte[] nonce = Arrays.copyOfRange(envelope, MAGIC.length + SALT_LENGTH, HEADER_LENGTH);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(envelope, 0, HEADER_LENGTH);
            return cipher.doFinal(envelope, HEADER_LENGTH, envelope.length - HEADER_LENGTH);
        } catch (GeneralSecurityException ex) {
            throw new IllegalArgumentException("密码错误或备份文件已损坏");
        }
    }

    private static SecretKeySpec key(char[] password, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, 256);
        byte[] encoded = null;
        try {
            encoded = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return new SecretKeySpec(encoded, "AES");
        } finally {
            spec.clearPassword();
            if (encoded != null) Arrays.fill(encoded, (byte) 0);
        }
    }

    private static void requirePassword(char[] password) {
        if (password == null || password.length < 12 || password.length > 1024) {
            throw new IllegalArgumentException("备份密码须为 12 至 1024 个字符");
        }
    }
}
