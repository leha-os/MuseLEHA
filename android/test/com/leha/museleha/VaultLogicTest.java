/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import java.util.Arrays;
import java.util.Collections;

/** JVM tests for Shared vault / connector grant rules. */
public final class VaultLogicTest {
    private static int pass, fail;

    private static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        check("sensitive default 15m",
                VaultLogic.defaultDurationMs(true) == VaultLogic.MIN_15);
        check("normal default 1h",
                VaultLogic.defaultDurationMs(false) == VaultLogic.HOUR_1);
        check("sensitive session clamped to 15m",
                VaultLogic.clampDurationMs(true, VaultLogic.SESSION)
                        == VaultLogic.MIN_15);
        check("sensitive 1h allowed",
                VaultLogic.clampDurationMs(true, VaultLogic.HOUR_1)
                        == VaultLogic.HOUR_1);
        check("normal session allowed",
                VaultLogic.clampDurationMs(false, VaultLogic.SESSION)
                        == VaultLogic.SESSION);
        check("zero -> default",
                VaultLogic.clampDurationMs(false, 0) == VaultLogic.HOUR_1);
        check("empty allowed = all may request",
                VaultLogic.canRequest(Collections.emptyList(), 7));
        check("allowed contains",
                VaultLogic.canRequest(Arrays.asList(2, 3), 3));
        check("allowed excludes",
                !VaultLogic.canRequest(Arrays.asList(2, 3), 4));
        long now = 1_000_000L;
        check("grant active", VaultLogic.grantActive(now + 1, false, now));
        check("grant expired", !VaultLogic.grantActive(now, false, now));
        check("grant revoked", !VaultLogic.grantActive(now + 9999, true, now));
        check("strict confirm sensitive", VaultLogic.needsStrictConfirm(true));
        check("no strict normal", !VaultLogic.needsStrictConfirm(false));
        System.out.println("VaultLogicTest " + pass + "/" + (pass + fail)
                + (fail == 0 ? " PASS" : " FAIL"));
        if (fail > 0) System.exit(1);
    }
}
