/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.spec.KeySpec;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * MuseLEHA encrypted backup format (Android-independent, JVM-testable):
 *   magic "MLEHA1" (6 bytes) | salt (16) | iv (12) | AES-256-GCM ciphertext+tag
 * Key: PBKDF2WithHmacSHA256, 120,000 iterations, 256-bit.
 * Streaming with manual update/doFinal so a wrong password reliably throws
 * (CipherInputStream can swallow the GCM tag failure on some providers).
 */
public final class Crypto {
    public static final byte[] MAGIC = "MLEHA1".getBytes(StandardCharsets.US_ASCII);
    private static final int SALT_LEN = 16;
    private static final int IV_LEN = 12;
    private static final int ITERATIONS = 120_000;
    private static final int KEY_BITS = 256;
    private static final int GCM_TAG_BITS = 128;
    private static final int BUF = 64 * 1024;

    private Crypto() {}

    public static boolean hasMagic(byte[] head) {
        if (head == null || head.length < MAGIC.length) return false;
        for (int i = 0; i < MAGIC.length; i++) {
            if (head[i] != MAGIC[i]) return false;
        }
        return true;
    }

    private static SecretKeySpec deriveKey(char[] password, byte[] salt) throws Exception {
        KeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, KEY_BITS);
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).getEncoded();
        return new SecretKeySpec(key, "AES");
    }

    public static void encrypt(InputStream in, OutputStream out, char[] password) throws Exception {
        SecureRandom rnd = new SecureRandom();
        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt),
                new GCMParameterSpec(GCM_TAG_BITS, iv));
        out.write(MAGIC);
        out.write(salt);
        out.write(iv);
        pump(in, out, cipher);
        out.flush();
    }

    /** Throws AEADBadTagException (wrapped) when the password is wrong. */
    public static void decrypt(InputStream in, OutputStream out, char[] password) throws Exception {
        byte[] header = new byte[MAGIC.length + SALT_LEN + IV_LEN];
        int n = 0;
        while (n < header.length) {
            int r = in.read(header, n, header.length - n);
            if (r < 0) throw new IOException("Tệp sao lưu bị hỏng (thiếu dữ liệu)");
            n += r;
        }
        if (!hasMagic(header)) throw new IOException("Không phải tệp sao lưu MuseLEHA đã mã hoá");
        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        System.arraycopy(header, MAGIC.length, salt, 0, SALT_LEN);
        System.arraycopy(header, MAGIC.length + SALT_LEN, iv, 0, IV_LEN);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt),
                new GCMParameterSpec(GCM_TAG_BITS, iv));
        pump(in, out, cipher);
        out.flush();
    }

    private static void pump(InputStream in, OutputStream out, Cipher cipher) throws Exception {
        byte[] buf = new byte[BUF];
        int r;
        while ((r = in.read(buf)) >= 0) {
            if (r == 0) continue;
            byte[] enc = cipher.update(buf, 0, r);
            if (enc != null && enc.length > 0) out.write(enc);
        }
        byte[] fin = cipher.doFinal();
        if (fin != null && fin.length > 0) out.write(fin);
    }
}
