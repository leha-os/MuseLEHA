package com.leha.museleha;

/** Pure schedule state logic (1.9.17): overdue warning, failure
 *  retry, never lose a job on send failure. JVM-testable. */
public final class ScheduleLogic {
    private ScheduleLogic() {}

    public static final int MAX_RETRIES = 3;
    public static final long RETRY_DELAY_MS = 15L * 60 * 1000;

    /** Next retry time after a failure, or 0 = stop auto-retry,
     *  keep the job for manual "Gửi ngay" (never delete/disable). */
    public static long retryNextRun(long now, int retryCountAfterFailure) {
        return retryCountAfterFailure <= MAX_RETRIES
                ? now + RETRY_DELAY_MS : 0;
    }

    public static boolean overdue(boolean enabled, long nextRun,
                                  long now, boolean occurrenceHandled) {
        return enabled && nextRun > 0 && !occurrenceHandled
                && nextRun < now - 90_000;
    }

    /** Short status for list rows: Tắt / Quá giờ / Lỗi / Đang bật. */
    public static String statusLabel(boolean enabled, long nextRun,
                                     long now, boolean occurrenceHandled,
                                     String lastError) {
        if (!enabled) return "Đang tắt";
        if (overdue(enabled, nextRun, now, occurrenceHandled)) {
            return "⚠ Quá giờ chưa gửi";
        }
        if (lastError != null && !lastError.isEmpty()) {
            return nextRun > 0 ? "⚠ Lỗi, sẽ gửi lại" : "⚠ Lỗi, chạm Gửi ngay";
        }
        return "Đang bật";
    }
}
