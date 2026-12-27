package com.leha.museleha;

/** Schedule failure/overdue logic: retry then keep for manual. */
public final class ScheduleLogicTest {
    private static int checks;
    private static void eq(Object want, Object got, String what) {
        checks++;
        if (!java.util.Objects.equals(want, got)) {
            throw new AssertionError(what + ": want " + want + " got " + got);
        }
    }
    public static void main(String[] args) {
        long now = 1_700_000_000_000L;
        eq(now + 900_000L, ScheduleLogic.retryNextRun(now, 1), "retry1 +15m");
        eq(now + 900_000L, ScheduleLogic.retryNextRun(now, 3), "retry3 +15m");
        eq(0L, ScheduleLogic.retryNextRun(now, 4), "retry4 stop, keep job");
        eq(true, ScheduleLogic.overdue(true, now - 3600_000, now, false),
                "overdue 1h");
        eq(false, ScheduleLogic.overdue(true, now - 60_000, now, false),
                "within 90s grace");
        eq(false, ScheduleLogic.overdue(true, now - 3600_000, now, true),
                "handled not overdue");
        eq(false, ScheduleLogic.overdue(false, now - 3600_000, now, false),
                "disabled not overdue");
        eq("Đang tắt", ScheduleLogic.statusLabel(false, 0, now, false, ""),
                "off label");
        eq("⚠ Quá giờ chưa gửi",
                ScheduleLogic.statusLabel(true, now - 3600_000, now, false, ""),
                "overdue label");
        eq("⚠ Lỗi, sẽ gửi lại",
                ScheduleLogic.statusLabel(true, now + 900_000, now, false, "x"),
                "error retry label");
        eq("⚠ Lỗi, chạm Gửi ngay",
                ScheduleLogic.statusLabel(true, 0, now, false, "x"),
                "error manual label");
        eq("Đang bật",
                ScheduleLogic.statusLabel(true, now + 3600_000, now, false, ""),
                "on label");
        System.out.println("ScheduleLogicTest: " + checks + " checks OK");
    }
}
