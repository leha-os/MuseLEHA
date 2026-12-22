/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import java.util.Arrays;
import java.util.Collections;

/** JVM tests for delete account/connector slot decisions. */
public final class DeleteLogicTest {
    private static int pass, fail;

    private static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        check("fallback first remaining",
                DeleteLogic.fallbackSlot(Arrays.asList(1, 2, 3), 1) == 2);
        check("fallback skips deleted middle",
                DeleteLogic.fallbackSlot(Arrays.asList(1, 2, 3), 2) == 1);
        check("fallback none when last",
                DeleteLogic.fallbackSlot(Collections.singletonList(3), 3) == 0);
        check("fallback empty", DeleteLogic.fallbackSlot(
                Collections.emptyList(), 1) == 0);
        check("remaining count",
                DeleteLogic.remainingCount(Arrays.asList(1, 2, 3), 2) == 2);
        check("is last", DeleteLogic.isLastAccount(
                Collections.singletonList(2), 2));
        check("not last", !DeleteLogic.isLastAccount(Arrays.asList(1, 2), 2));
        check("deleting active switches",
                DeleteLogic.slotAfterDelete(Arrays.asList(1, 2), 1, 1) == 2);
        check("deleting other keeps current",
                DeleteLogic.slotAfterDelete(Arrays.asList(1, 2), 2, 1) == 1);
        check("deleting last active -> fresh empty",
                DeleteLogic.slotAfterDelete(
                        Collections.singletonList(1), 1, 1) == 0);
        check("deleted slot reused by add",
                DeleteLogic.firstFreeSlot(Arrays.asList(1, 3), 15) == 2);
        check("first free when empty",
                DeleteLogic.firstFreeSlot(Collections.emptyList(), 15) == 1);
        check("full no free slot",
                DeleteLogic.firstFreeSlot(Arrays.asList(1, 2), 2) == 0);
        System.out.println("DeleteLogicTest " + pass + "/" + (pass + fail)
                + (fail == 0 ? " PASS" : " FAIL"));
        if (fail > 0) System.exit(1);
    }
}
