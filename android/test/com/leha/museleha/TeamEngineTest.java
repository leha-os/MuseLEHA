/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/** JVM tests for Team Muse coordination pure logic. Run:
 *  javac -encoding UTF-8 -d /tmp/mltest src/java/com/leha/museleha/TeamEngine.java \
 *        src/test/com/leha/museleha/TeamEngineTest.java
 *  java -cp /tmp/mltest com.leha.museleha.TeamEngineTest */
public final class TeamEngineTest {
    private static int passed = 0;

    private static void eq(String label, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected
                    + "> but got <" + actual + ">");
        }
        passed++;
        System.out.println("PASS " + label + " -> " + actual);
    }

    private static void isTrue(String label, boolean value) {
        eq(label, Boolean.TRUE, value);
    }

    public static void main(String[] args) {
        String token = TeamEngine.markerToken(
                TeamEngine.stepKey("run1", TeamEngine.STEP_KIEM, 1));

        // ---- verdict parsing: token marker is primary ----
        eq("verdict-marker-pass", TeamEngine.VERDICT_PASS, TeamEngine.parseVerdict(
                "ĐẠT\n1. Đủ mục.\n" + TeamEngine.verdictMarker(token, true), token));
        eq("verdict-marker-fail", TeamEngine.VERDICT_FAIL, TeamEngine.parseVerdict(
                "CHƯA ĐẠT\n1. Thiếu mục 2.\n" + TeamEngine.verdictMarker(token, false), token));
        // NOT YET PASS contains PASS: must not be read as pass.
        eq("verdict-chua-dat-not-pass", TeamEngine.VERDICT_FAIL,
                TeamEngine.parseVerdict(TeamEngine.verdictMarker(token, false), token));
        // Old round's marker in same chat must not override this round.
        String oldToken = TeamEngine.markerToken(
                TeamEngine.stepKey("run1", TeamEngine.STEP_KIEM, 2));
        eq("verdict-token-scoped", TeamEngine.VERDICT_FAIL, TeamEngine.parseVerdict(
                TeamEngine.verdictMarker(oldToken, true) + "\n...chat cũ...\n"
                        + "CHƯA ĐẠT\nlỗi\n" + TeamEngine.verdictMarker(token, false), token));
        // Diacritic-less marker still parsed (Muse may drop diacritics).
        eq("verdict-marker-nodiacritics", TeamEngine.VERDICT_PASS,
                TeamEngine.parseVerdict("===KET LUAN " + token + ": DAT===", token));
        // Fallback: standalone first line, markdown tolerated.
        eq("verdict-fallback-pass", TeamEngine.VERDICT_PASS,
                TeamEngine.parseVerdict("**ĐẠT**\nMọi mục đều đủ.", token));
        eq("verdict-fallback-fail", TeamEngine.VERDICT_FAIL,
                TeamEngine.parseVerdict("CHƯA ĐẠT\n- Thiếu bảng số liệu.", token));
        // Our own prompt echo must never parse as a verdict.
        String prompt = TeamEngine.kiemPrompt("Báo cáo tuần", "Làm báo cáo",
                Arrays.asList("Đủ số liệu", "Đúng mẫu"), Arrays.asList("kq.xlsx"),
                1, 2, token);
        eq("verdict-prompt-echo-unknown", TeamEngine.VERDICT_UNKNOWN,
                TeamEngine.parseVerdict(prompt, token));
        // Prompt echo above a real reply: reply's marker wins.
        eq("verdict-echo-plus-reply", TeamEngine.VERDICT_PASS,
                TeamEngine.parseVerdict(prompt + "\nĐẠT\nĐủ hết.\n"
                        + TeamEngine.verdictMarker(token, true), token));
        eq("verdict-empty", TeamEngine.VERDICT_UNKNOWN,
                TeamEngine.parseVerdict("", token));
        eq("verdict-null", TeamEngine.VERDICT_UNKNOWN,
                TeamEngine.parseVerdict(null, token));
        eq("verdict-prose-unknown", TeamEngine.VERDICT_UNKNOWN,
                TeamEngine.parseVerdict("Kết quả khá đạt yêu cầu chung.", token));

        // ---- defects extraction ----
        String defects = TeamEngine.extractDefects(
                "CHƯA ĐẠT\n1. Thiếu mục 2.\n2. Sai số liệu dòng 5.\n"
                        + TeamEngine.verdictMarker(token, false), token);
        isTrue("defects-contains", defects.contains("Thiếu mục 2")
                && defects.contains("Sai số liệu"));
        isTrue("defects-no-marker", !defects.contains("KẾT LUẬN"));

        // ---- completion marker ----
        isTrue("completion-marker", TeamEngine.hasCompletionMarker(
                "xong\n" + TeamEngine.completionMarker(token), token));
        isTrue("completion-marker-absent", !TeamEngine.hasCompletionMarker(
                "xong rồi", token));
        // Marker quoted mid-sentence in our prompt is not a completion.
        isTrue("completion-marker-echo-not-counted", !TeamEngine.hasCompletionMarker(
                TeamEngine.lamPrompt("Báo cáo", "Viết", Arrays.asList("Đủ"),
                        Arrays.asList(), 1, 2, "", token), token));

        // ---- state machine ----
        TeamEngine.Transition t;
        t = TeamEngine.afterStep(TeamEngine.STEP_LAM, 1, 2,
                TeamEngine.VERDICT_UNKNOWN, true, true);
        eq("trans-lam-to-kiem", TeamEngine.STEP_KIEM, t.nextStep);
        eq("trans-lam-round", 1, t.nextRound);

        t = TeamEngine.afterStep(TeamEngine.STEP_KIEM, 1, 2,
                TeamEngine.VERDICT_PASS, true, true);
        eq("trans-kiem-pass-to-chot", TeamEngine.STEP_CHOT, t.nextStep);

        t = TeamEngine.afterStep(TeamEngine.STEP_KIEM, 1, 2,
                TeamEngine.VERDICT_FAIL, true, true);
        eq("trans-kiem-fail-loop", TeamEngine.STEP_LAM, t.nextStep);
        eq("trans-kiem-fail-round2", 2, t.nextRound);
        eq("trans-kiem-fail-not-exhausted", Boolean.FALSE, t.roundsExhausted);

        t = TeamEngine.afterStep(TeamEngine.STEP_KIEM, 2, 2,
                TeamEngine.VERDICT_FAIL, true, true);
        eq("trans-kiem-exhausted-to-chot", TeamEngine.STEP_CHOT, t.nextStep);
        eq("trans-kiem-exhausted-flag", Boolean.TRUE, t.roundsExhausted);

        // Round cap is enforced even if caller passes round > max.
        t = TeamEngine.afterStep(TeamEngine.STEP_KIEM, 3, 2,
                TeamEngine.VERDICT_FAIL, true, true);
        eq("trans-round-cap", TeamEngine.STEP_CHOT, t.nextStep);

        t = TeamEngine.afterStep(TeamEngine.STEP_KIEM, 1, 2,
                TeamEngine.VERDICT_UNKNOWN, true, true);
        eq("trans-kiem-unknown-error", TeamEngine.ST_ERROR, t.status);

        t = TeamEngine.afterStep(TeamEngine.STEP_CHOT, 1, 2,
                TeamEngine.VERDICT_PASS, true, true);
        eq("trans-chot-gate-waits", TeamEngine.ST_WAIT_APPROVAL, t.status);
        eq("trans-chot-gate-next-report", TeamEngine.STEP_REPORT, t.nextStep);

        t = TeamEngine.afterStep(TeamEngine.STEP_CHOT, 1, 2,
                TeamEngine.VERDICT_PASS, false, true);
        eq("trans-chot-nogate-report", TeamEngine.STEP_REPORT, t.nextStep);
        eq("trans-chot-nogate-running", TeamEngine.ST_RUNNING, t.status);

        t = TeamEngine.afterStep(TeamEngine.STEP_CHOT, 1, 2,
                TeamEngine.VERDICT_PASS, false, false);
        eq("trans-chot-inapp-done", TeamEngine.ST_DONE, t.status);
        eq("trans-chot-inapp-nostep", "", t.nextStep);

        t = TeamEngine.afterStep(TeamEngine.STEP_REPORT, 1, 2,
                TeamEngine.VERDICT_UNKNOWN, true, true);
        eq("trans-report-done", TeamEngine.ST_DONE, t.status);

        // ---- checklist ----
        List<String> cl = TeamEngine.parseChecklist(
                "1. Đủ số liệu\n- Đúng mẫu\n\n• Không lỗi chính tả\n  ");
        eq("checklist-size", 3, cl.size());
        eq("checklist-first", "Đủ số liệu", cl.get(0));
        isTrue("checklist-format", TeamEngine.formatChecklist(cl)
                .startsWith("1. Đủ số liệu"));

        // ---- wakeup math ----
        Calendar fri = Calendar.getInstance();
        fri.set(2026, Calendar.DECEMBER, 25, 10, 0, 0); // Friday
        fri.set(Calendar.MILLISECOND, 0);
        long after = fri.getTimeInMillis();
        // Daily 08:00 after Fri 10:00 -> Sat 08:00.
        Calendar expect = (Calendar) fri.clone();
        expect.add(Calendar.DAY_OF_YEAR, 1);
        expect.set(Calendar.HOUR_OF_DAY, 8);
        expect.set(Calendar.MINUTE, 0);
        eq("wakeup-daily", expect.getTimeInMillis(),
                TeamEngine.nextWakeup(TeamEngine.REPEAT_DAILY, 8, 0, 0, after));
        // Weekdays 08:00 after Fri 10:00 -> Mon 08:00 (skip weekend).
        expect.add(Calendar.DAY_OF_YEAR, 2);
        eq("wakeup-weekdays-skip-weekend", expect.getTimeInMillis(),
                TeamEngine.nextWakeup(TeamEngine.REPEAT_WEEKDAYS, 8, 0, 0, after));
        // Once without date, time still ahead today -> today.
        Calendar today11 = (Calendar) fri.clone();
        today11.set(Calendar.HOUR_OF_DAY, 11);
        today11.set(Calendar.MINUTE, 30);
        eq("wakeup-once-today", today11.getTimeInMillis(),
                TeamEngine.nextWakeup(TeamEngine.REPEAT_ONCE, 11, 30, 0, after));
        // Once with past date -> none.
        eq("wakeup-once-past-date", 0L,
                TeamEngine.nextWakeup(TeamEngine.REPEAT_ONCE, 8, 0,
                        after - 86_400_000L, after));
        // Strictly after: exact same instant rolls to next day (daily).
        Calendar nextDay10 = (Calendar) fri.clone();
        nextDay10.add(Calendar.DAY_OF_YEAR, 1);
        eq("wakeup-strictly-after", nextDay10.getTimeInMillis(),
                TeamEngine.nextWakeup(TeamEngine.REPEAT_DAILY, 10, 0, 0, after));

        // ---- clamps + keys ----
        eq("clamp-rounds-low", 1, TeamEngine.clampRounds(0));
        eq("clamp-rounds-high", 5, TeamEngine.clampRounds(99));
        eq("clamp-delay", 120, TeamEngine.clampDelayMinutes(999));
        eq("step-key", "r1:kiem:2",
                TeamEngine.stepKey("r1", TeamEngine.STEP_KIEM, 2));
        isTrue("token-stable", TeamEngine.markerToken("a:b:1")
                .equals(TeamEngine.markerToken("a:b:1")));
        isTrue("token-differs", !TeamEngine.markerToken("a:b:1")
                .equals(TeamEngine.markerToken("a:b:2")));

        // ---- prompts carry checklist + marker, no standalone verdict ----
        String lam = TeamEngine.lamPrompt("Báo cáo", "Viết báo cáo",
                Arrays.asList("Đủ số"), Arrays.asList("in.xlsx"), 2, 2,
                "Thiếu mục 2", token);
        isTrue("lam-prompt-defects", lam.contains("Thiếu mục 2"));
        isTrue("lam-prompt-marker", lam.contains(TeamEngine.completionMarker(token)));
        String report = TeamEngine.reportText("Báo cáo", "Viết báo cáo", 2, 2,
                "ĐẠT ở vòng 2", Arrays.asList("final.xlsx"), "Tóm tắt", "");
        isTrue("report-has-file", report.contains("final.xlsx"));
        isTrue("report-has-limit-note", report.contains("best-effort"));

        System.out.println("ALL " + passed + " TESTS PASS");
    }
}
