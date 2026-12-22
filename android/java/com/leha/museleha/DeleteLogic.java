/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import java.util.List;

/** Pure delete-account / delete-connector decisions (JVM-testable). */
public final class DeleteLogic {
    private DeleteLogic() {}

    /** First remaining used slot after deleting {@code deleted}, else 0. */
    public static int fallbackSlot(List<Integer> usedSlots, int deleted) {
        if (usedSlots == null) return 0;
        for (Integer s : usedSlots) {
            if (s != null && s > 0 && s != deleted) return s;
        }
        return 0;
    }

    public static int remainingCount(List<Integer> usedSlots, int deleted) {
        int n = 0;
        if (usedSlots != null) {
            for (Integer s : usedSlots) {
                if (s != null && s > 0 && s != deleted) n++;
            }
        }
        return n;
    }

    /** True when deleting leaves no account: keep one fresh empty slot. */
    public static boolean isLastAccount(List<Integer> usedSlots, int deleted) {
        return remainingCount(usedSlots, deleted) == 0;
    }

    /** Slot the UI must move to after deletion (0 = fresh empty slot). */
    public static int slotAfterDelete(List<Integer> usedSlots, int deleted,
                                      int current) {
        if (current != deleted) return current;
        return fallbackSlot(usedSlots, deleted);
    }

    /** First free slot 1..max not in usedSlots, else 0 (full). Deleted
     *  slots are absent from usedSlots, so +Add reuses them. */
    public static int firstFreeSlot(List<Integer> usedSlots, int max) {
        for (int i = 1; i <= max; i++) {
            if (usedSlots == null || !usedSlots.contains(i)) return i;
        }
        return 0;
    }
}
