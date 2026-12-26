package com.leha.museleha;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Profile PIN lock (1.9.15, Pawxy-style profile lock done right):
 * the PIN itself is NEVER stored. Only a PBKDF2-HMAC-SHA256 record
 * (120,000 iterations, 16-byte random salt, 256-bit hash) is kept,
 * encoded as "v1$<iterations>$<saltB64>$<hashB64>". Verification is
 * constant-time. Pure logic, JVM testable; Android UI (PIN dialog +
 * framework BiometricPrompt) lives in ProfileLockUi, Desktop mirrors
 * this in pin-lock.js with the identical record format.
 */
public final class PinLock {
    private PinLock() {}

    public static final int ITERATIONS = 120_000;
    public static final int MIN_PIN_LENGTH = 4;
    public static final int MAX_PIN_LENGTH = 12;

    /** Brute-force policy: lock after every 5 failures, escalating. */
    public static final int FAILS_PER_LOCK = 5;

    public static boolean validPin(String pin) {
        if (pin == null) return false;
        String p = pin.trim();
        if (p.length() < MIN_PIN_LENGTH || p.length() > MAX_PIN_LENGTH) {
            return false;
        }
        for (int i = 0; i < p.length(); i++) {
            if (!Character.isDigit(p.charAt(i))) return false;
        }
        return true;
    }

    private static byte[] derive(String pin, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt,
                    iterations, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
        } catch (Exception e) {
            return new byte[0];
        }
    }

    /** New record for a PIN, or "" when the PIN shape is invalid. */
    public static String createRecord(String pin) {
        if (!validPin(pin)) return "";
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        byte[] hash = derive(pin.trim(), salt, ITERATIONS);
        if (hash.length == 0) return "";
        Base64.Encoder enc = Base64.getEncoder();
        return "v1$" + ITERATIONS + "$" + enc.encodeToString(salt)
                + "$" + enc.encodeToString(hash);
    }

    public static boolean hasRecord(String record) {
        return record != null && record.startsWith("v1$");
    }

    /** Constant-time verify; malformed record/PIN simply fails. */
    public static boolean verify(String record, String pin) {
        if (!hasRecord(record) || pin == null) return false;
        try {
            String[] parts = record.split("\\$");
            if (parts.length != 4) return false;
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 10_000 || iterations > 2_000_000) return false;
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            byte[] actual = derive(pin.trim(), salt, iterations);
            return actual.length == expected.length
                    && MessageDigest.isEqual(actual, expected);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Lockout seconds after {@code failures} consecutive failures:
     * 0 until 5, then 30s, 60s, 300s for each further block of 5.
     * Caller persists (failures, lockedUntilMs) so it survives restart.
     */
    public static int lockoutSeconds(int failures) {
        if (failures < FAILS_PER_LOCK) return 0;
        int block = failures / FAILS_PER_LOCK; // 1,2,3...
        if (block == 1) return 30;
        if (block == 2) return 60;
        return 300;
    }

    /** Remaining lockout ms at {@code nowMs}; 0 when not locked out. */
    public static long lockoutRemainingMs(long lockedUntilMs, long nowMs) {
        return Math.max(0L, lockedUntilMs - nowMs);
    }

    /** Record with the hash redacted, safe for logs/UI summaries. */
    public static String describe(String record) {
        if (!hasRecord(record)) return "Chưa đặt PIN";
        return "PIN đã đặt (PBKDF2, không lưu mã gốc)";
    }

    static byte[] utf8(String s) {
        return s == null ? new byte[0]
                : s.getBytes(StandardCharsets.UTF_8);
    }
}
