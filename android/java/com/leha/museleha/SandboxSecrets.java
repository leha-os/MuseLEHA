package com.leha.museleha;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * At-rest encryption for the per-account proxy password. There was
 * no existing secure store for credentials (Crypto.java is the
 * passphrase-based backup format; VaultStore deliberately never
 * holds passwords), so this uses an AndroidKeyStore AES-256-GCM
 * key that never leaves the device: accounts.json only ever holds
 * Base64(iv || ciphertext). Consequence, stated in the settings UI:
 * a backup restored on another device cannot decrypt the password
 * and it must be re-entered there. On any failure encrypt returns
 * "" — the password is dropped, never stored in plain text.
 */
public final class SandboxSecrets {
    private static final String ALIAS = "museleha_proxy_password";
    private static final int IV_LEN = 12;
    private static final int GCM_TAG_BITS = 128;

    private SandboxSecrets() {}

    private static synchronized SecretKey key(boolean create) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null))
                    .getSecretKey();
        }
        if (!create) return null;
        KeyGenerator gen = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return gen.generateKey();
    }

    /** True when a password can be stored encrypted on this device. */
    public static boolean canEncrypt() {
        try {
            return key(true) != null;
        } catch (Exception e) {
            return false;
        }
    }

    /** Plain -> Base64(iv || ciphertext); "" for empty/failure. */
    public static String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) return "";
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
            byte[] iv = cipher.getIV();
            byte[] body = cipher.doFinal(
                    plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + body.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(body, 0, out, iv.length, body.length);
            return Base64.encodeToString(out, Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }

    /** Base64(iv || ciphertext) -> plain; "" for empty/failure
     *  (e.g. backup restored on a different device). */
    public static String decrypt(String encoded) {
        if (encoded == null || encoded.isEmpty()) return "";
        try {
            SecretKey key = key(false);
            if (key == null) return "";
            byte[] raw = Base64.decode(encoded, Base64.NO_WRAP);
            if (raw.length <= IV_LEN) return "";
            byte[] iv = new byte[IV_LEN];
            System.arraycopy(raw, 0, iv, 0, IV_LEN);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key,
                    new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plain = cipher.doFinal(raw, IV_LEN, raw.length - IV_LEN);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
