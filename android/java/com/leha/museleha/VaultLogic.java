/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import java.util.List;

/** Pure grant/approval rules for Shared vault (unit-tested on JVM). */
public final class VaultLogic {
    private VaultLogic() {}

    public static final long MIN_15 = 15L * 60_000L;
    public static final long HOUR_1 = 60L * 60_000L;
    public static final long SESSION = 8L * 60L * 60_000L;

    /** Sensitive admin panels always default to the shortest grant. */
    public static long defaultDurationMs(boolean sensitive) {
        return sensitive ? MIN_15 : HOUR_1;
    }

    /** Sensitive services may never take the long session grant. */
    public static long clampDurationMs(boolean sensitive, long requestedMs) {
        if (requestedMs <= 0) return defaultDurationMs(sensitive);
        if (sensitive && requestedMs > HOUR_1) return MIN_15;
        return Math.min(requestedMs, SESSION);
    }

    /** Empty allowed list = every Muse may request (approval still required). */
    public static boolean canRequest(List<Integer> allowedSlots, int slot) {
        return allowedSlots == null || allowedSlots.isEmpty()
                || allowedSlots.contains(slot);
    }

    public static boolean grantActive(long expiresAt, boolean revoked, long now) {
        return !revoked && expiresAt > now;
    }

    public static boolean needsStrictConfirm(boolean sensitive) {
        return sensitive;
    }

    public static String durationLabel(long ms) {
        if (ms <= MIN_15) return "15 phút";
        if (ms <= HOUR_1) return "1 giờ";
        return "Phiên làm việc";
    }
}
