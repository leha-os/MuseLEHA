/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Pure logic for TEAM MUSE COORDINATION MODE ("Team Muse coordination"):
 * verdict parsing, the Do -> Cross-check -> Finalize state machine,
 * prompt builders, wakeup schedule math and report text.
 *
 * No Android imports on purpose: this file compiles and tests on a plain
 * JVM exactly like FileNames (see test/com/leha/museleha/TeamEngineTest.java).
 * Persistence + Android dispatch live in TeamStore / Scheduler /
 * AccountService; they feed plain values in and act on the results.
 *
 * Honest limits (also shown in the UI): everything depends on the Muse
 * web UI staying recognisable, on the checker Muse actually writing the
 * verdict line it was told to write, and on best-effort capture of the
 * reply text / auto-downloaded files. Nothing here can prove a reply is
 * correct; the checklist cross-check and Ha's approval gate are the
 * quality controls, not a guarantee.
 */
public final class TeamEngine {
    private TeamEngine() {}

    // ---------- statuses ----------
    public static final String ST_IDLE = "idle";               // Ready
    public static final String ST_RUNNING = "running";         // Running
    public static final String ST_WAIT_APPROVAL = "wait_approval"; // Waiting for owner approval
    public static final String ST_DONE = "done";               // Done
    public static final String ST_ERROR = "error";             // Error
    public static final String ST_PAUSED = "paused";           // Paused

    // ---------- steps ----------
    public static final String STEP_LAM = "lam";         // Do
    public static final String STEP_KIEM = "kiem";       // Cross-check
    public static final String STEP_CHOT = "chot";       // Finalize
    public static final String STEP_REPORT = "report";   // Send report to target
    public static final String STEP_CAPTURE = "capture"; // Re-read the conclusion

    // ---------- wakeup repeat ----------
    public static final int REPEAT_ONCE = 0;
    public static final int REPEAT_DAILY = 1;
    public static final int REPEAT_WEEKDAYS = 2; // Mon..Fri

    // ---------- verdicts ----------
    public static final int VERDICT_UNKNOWN = 0;
    public static final int VERDICT_PASS = 1;  // PASS
    public static final int VERDICT_FAIL = 2;  // NOT YET PASS

    public static final int DEFAULT_MAX_ROUNDS = 2;
    public static final int DEFAULT_DELAY_MINUTES = 2;

    // ---------- labels (Vietnamese, full diacritics) ----------

    public static String stepLabel(String step) {
        if (STEP_LAM.equals(step)) return "Làm";
        if (STEP_KIEM.equals(step)) return "Kiểm chéo";
        if (STEP_CHOT.equals(step)) return "Chốt final";
        if (STEP_REPORT.equals(step)) return "Gửi báo cáo";
        if (STEP_CAPTURE.equals(step)) return "Đọc lại kết luận";
        return "—";
    }

    public static String statusLabel(String status, String currentStep,
                                     int round, int maxRounds) {
        if (ST_RUNNING.equals(status)) {
            String s = "Đang chạy · " + stepLabel(currentStep);
            if (round > 0 && (STEP_LAM.equals(currentStep)
                    || STEP_KIEM.equals(currentStep))) {
                s += " · vòng " + round + "/" + Math.max(1, maxRounds);
            }
            return s;
        }
        if (ST_WAIT_APPROVAL.equals(status)) return "Chờ Ha duyệt";
        if (ST_DONE.equals(status)) return "Hoàn tất";
        if (ST_ERROR.equals(status)) return "Lỗi";
        if (ST_PAUSED.equals(status)) return "Tạm dừng";
        return "Sẵn sàng";
    }

    public static String repeatLabel(int repeat) {
        if (repeat == REPEAT_ONCE) return "Một lần";
        if (repeat == REPEAT_WEEKDAYS) return "Ngày trong tuần (T2–T6)";
        return "Hằng ngày";
    }

    public static String verdictLabel(int verdict) {
        if (verdict == VERDICT_PASS) return "ĐẠT";
        if (verdict == VERDICT_FAIL) return "CHƯA ĐẠT";
        return "CHƯA RÕ";
    }

    // ---------- idempotency keys + markers ----------

    /** Unique key of one step execution: re-entry/retry can never re-send it. */
    public static String stepKey(String runId, String step, int round) {
        return runId + ":" + step + ":" + round;
    }

    /**
     * Short token embedded in the prompt's marker lines, derived from the
     * step key. The captured page tail also contains our own prompt and
     * earlier rounds in the same chat; the token makes the real reply's
     * marker unambiguous.
     */
    public static String markerToken(String stepKey) {
        int h = stepKey == null ? 0 : stepKey.hashCode();
        return String.format(Locale.ROOT, "%06x", h & 0xffffff).toUpperCase(Locale.ROOT);
    }

    /** Line the Do/Finalize Muse must end its reply with. */
    public static String completionMarker(String token) {
        return "===HOÀN THÀNH " + token + "===";
    }

    /** Line the Cross-check Muse must end its reply with. */
    public static String verdictMarker(String token, boolean pass) {
        return "===KẾT LUẬN " + token + ": " + (pass ? "ĐẠT" : "CHƯA ĐẠT") + "===";
    }

    /**
     * True when some line of {@code text} is exactly the completion marker
     * (markdown emphasis tolerated). Standalone-line matching is essential:
     * our own prompt quotes the marker mid-sentence, and the captured page
     * tail contains that prompt echo above the real reply.
     */
    public static boolean hasCompletionMarker(String text, String token) {
        if (text == null || token == null) return false;
        String want = "===HOAN THANH " + token.toUpperCase(Locale.ROOT) + "===";
        for (String raw : text.split("\n")) {
            if (fold(stripMarkdown(raw)).equals(want)) return true;
        }
        return false;
    }

    private static String stripMarkdown(String line) {
        return line == null ? "" : line.trim()
                .replaceAll("^[#>*\\s]+", "")
                .replaceAll("[*_`\\s]+$", "")
                .trim();
    }

    /** Uppercase + strip diacritics, for tolerant marker matching. */
    static String fold(String text) {
        if (text == null) return "";
        String n = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}+", "")
                .replace('\u0111', 'D').replace('\u0110', 'D')
                .toUpperCase(Locale.ROOT);
    }

    /**
     * Parse the checker verdict from captured reply text.
     * Primary: the token marker line (last occurrence wins, so an earlier
     * round quoted in the same chat cannot override this round).
     * Fallback: a standalone line that is exactly PASS / NOT YET PASS
     * (the checker is told to put that as its first line). Our own prompt
     * never contains such a standalone line, so the fallback cannot match
     * the prompt echo; it can in principle match an old reply in the same
     * chat, which is why the token marker is primary.
     * "NOT YET PASS" is always tested before "PASS" (it contains it).
     */
    public static int parseVerdict(String text, String token) {
        if (text == null || text.trim().isEmpty()) return VERDICT_UNKNOWN;
        if (token != null && !token.isEmpty()) {
            // Standalone marker line only: the prompt quotes both marker
            // variants mid-sentence, so a substring search would read the
            // prompt echo itself as a verdict. Last marker line wins.
            String prefix = "===KET LUAN " + token.toUpperCase(Locale.ROOT);
            int verdict = VERDICT_UNKNOWN;
            for (String raw : text.split("\n")) {
                String line = fold(stripMarkdown(raw));
                if (!line.startsWith(prefix)) continue;
                if (line.contains("CHUA DAT")) verdict = VERDICT_FAIL;
                else if (line.contains("DAT")) verdict = VERDICT_PASS;
            }
            if (verdict != VERDICT_UNKNOWN) return verdict;
            // Marker absent/mangled: fall through to standalone-line check.
        }
        int verdict = VERDICT_UNKNOWN;
        for (String raw : text.split("\n")) {
            String line = raw.trim()
                    .replaceAll("^[#>*\\-\\s]+", "")
                    .replaceAll("[*_`\\s]+$", "")
                    .trim();
            String f = fold(line);
            if (f.equals("CHUA DAT")) verdict = VERDICT_FAIL;
            else if (f.equals("DAT")) verdict = VERDICT_PASS;
        }
        return verdict;
    }

    /**
     * Defect list from a NOT YET PASS reply: everything after the verdict
     * marker/first line, capped. Empty string when nothing usable.
     */
    public static String extractDefects(String text, String token) {
        if (text == null) return "";
        String body = text;
        if (token != null && !token.isEmpty()) {
            // Defects are listed before the closing standalone marker line.
            String prefix = "===KET LUAN " + token.toUpperCase(Locale.ROOT);
            String[] lines = text.split("\n", -1);
            int markerLine = -1;
            for (int i = 0; i < lines.length; i++) {
                if (fold(stripMarkdown(lines[i])).startsWith(prefix)) markerLine = i;
            }
            if (markerLine >= 0) {
                StringBuilder keep = new StringBuilder();
                for (int i = 0; i < markerLine; i++) keep.append(lines[i]).append('\n');
                body = keep.toString();
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String raw : body.split("\n")) {
            String f = fold(raw.trim());
            if (f.equals("DAT") || f.equals("CHUA DAT")) continue; // verdict line
            if (f.startsWith("===KET LUAN") || f.startsWith("===HOAN THANH")) continue;
            sb.append(raw).append('\n');
        }
        String out = sb.toString().trim();
        // Keep the tail: the defect list is the end of the reply, while the
        // head of a page capture is older chat history / prompt echo.
        if (out.length() > 3000) out = out.substring(out.length() - 3000).trim();
        return out;
    }

    /** Last {@code maxChars} of captured text, trimmed (for logs/reports). */
    public static String tail(String text, int maxChars) {
        if (text == null) return "";
        String t = text.trim();
        return t.length() > maxChars ? t.substring(t.length() - maxChars).trim() : t;
    }

    // ---------- state machine ----------

    /** Result of finishing one step: where the workflow goes next. */
    public static final class Transition {
        public String nextStep = "";   // "" = no further step
        public int nextRound;
        public String status = ST_RUNNING;
        public boolean roundsExhausted; // NOT YET PASS but out of rounds -> Finalize
        public String reason = "";
    }

    /**
     * Pure transition after a step completes successfully (send + capture).
     * Send/capture failures are handled by the driver as ST_ERROR and never
     * reach here, except an unreadable verdict, which is an error here too
     * (the driver first retries capture once before giving up).
     */
    public static Transition afterStep(String step, int round, int maxRounds,
                                       int verdict, boolean approvalGate,
                                       boolean hasReportDest) {
        Transition t = new Transition();
        int max = Math.max(1, maxRounds);
        int r = Math.max(1, round);
        t.nextRound = r;
        if (STEP_LAM.equals(step)) {
            t.nextStep = STEP_KIEM;
        } else if (STEP_KIEM.equals(step) || STEP_CAPTURE.equals(step)) {
            if (verdict == VERDICT_PASS) {
                t.nextStep = STEP_CHOT;
                t.reason = "Kiểm chéo ĐẠT ở vòng " + r;
            } else if (verdict == VERDICT_FAIL && r < max) {
                t.nextStep = STEP_LAM;
                t.nextRound = r + 1;
                t.reason = "Kiểm chéo CHƯA ĐẠT ở vòng " + r
                        + ", gửi lỗi về Làm sửa (vòng " + (r + 1) + "/" + max + ")";
            } else if (verdict == VERDICT_FAIL) {
                t.nextStep = STEP_CHOT;
                t.roundsExhausted = true;
                t.reason = "Kiểm chéo CHƯA ĐẠT và đã hết " + max
                        + " vòng kiểm chéo, chuyển Chốt final kèm danh sách lỗi còn lại";
            } else {
                t.status = ST_ERROR;
                t.reason = "Không đọc được kết luận ĐẠT/CHƯA ĐẠT của bước Kiểm chéo"
                        + " (Muse kiểm chéo có thể chưa trả lời xong, trả lời khác"
                        + " định dạng, hoặc giao diện Muse đã thay đổi)";
            }
        } else if (STEP_CHOT.equals(step)) {
            if (approvalGate) {
                t.nextStep = STEP_REPORT; // held until Ha approves
                t.status = ST_WAIT_APPROVAL;
                t.reason = "Chốt final xong, chờ Ha duyệt trước khi gửi báo cáo ra ngoài";
            } else if (hasReportDest) {
                t.nextStep = STEP_REPORT;
                t.reason = "Chốt final xong, gửi báo cáo tới đích đã chọn";
            } else {
                t.status = ST_DONE;
                t.reason = "Chốt final xong, báo cáo lưu trong app (không gửi ra ngoài)";
            }
        } else if (STEP_REPORT.equals(step)) {
            t.status = ST_DONE;
            t.reason = "Đã gửi báo cáo final tới đích";
        } else {
            t.status = ST_ERROR;
            t.reason = "Bước không xác định: " + step;
        }
        return t;
    }

    // ---------- checklist ----------

    /** One criterion per line; blank lines and leading bullets/numbers dropped. */
    public static List<String> parseChecklist(String multiline) {
        List<String> out = new ArrayList<>();
        if (multiline == null) return out;
        for (String raw : multiline.split("\n")) {
            String line = raw.trim()
                    .replaceAll("^[-*•]\\s+", "")
                    .replaceAll("^\\d+[.)]\\s+", "")
                    .trim();
            if (!line.isEmpty()) out.add(line);
        }
        return out;
    }

    public static String formatChecklist(List<String> checklist) {
        StringBuilder sb = new StringBuilder();
        if (checklist != null) {
            for (int i = 0; i < checklist.size(); i++) {
                sb.append(i + 1).append(". ").append(checklist.get(i)).append('\n');
            }
        }
        return sb.toString().trim();
    }

    public static String joinNames(List<String> names) {
        if (names == null || names.isEmpty()) return "(không có)";
        StringBuilder sb = new StringBuilder();
        for (String n : names) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(n);
        }
        return sb.toString();
    }

    // ---------- prompt builders ----------
    // NOTE: no prompt below contains a standalone PASS / NOT YET PASS line, so
    // the verdict fallback parser can never match our own prompt echo.

    public static String lamPrompt(String workflowName, String task,
                                   List<String> checklist, List<String> inputNames,
                                   int round, int maxRounds, String defects,
                                   String token) {
        StringBuilder sb = new StringBuilder();
        sb.append("[Đội Muse phối hợp · Bước LÀM · vòng ").append(round)
                .append('/').append(Math.max(1, maxRounds)).append("]\n");
        sb.append("Quy trình: ").append(safe(workflowName)).append('\n');
        sb.append("Bạn là Muse phụ trách LÀM. Một Muse khác sẽ KIỂM CHÉO kết quả "
                + "của bạn theo đúng checklist dưới đây, rồi một Muse CHỐT FINAL.\n\n");
        sb.append("NHIỆM VỤ:\n").append(safe(task)).append("\n\n");
        sb.append("CHECKLIST CHẤT LƯỢNG (kết quả phải đạt từng mục):\n")
                .append(formatChecklist(checklist)).append("\n\n");
        if (inputNames != null && !inputNames.isEmpty()) {
            sb.append("FILE ĐÍNH KÈM tin nhắn này (đầu vào"
                    + (round > 1 ? " + kết quả vòng trước" : "") + "): ")
                    .append(joinNames(inputNames)).append("\n\n");
        }
        if (defects != null && !defects.trim().isEmpty()) {
            sb.append("LỖI KIỂM CHÉO PHÁT HIỆN Ở VÒNG TRƯỚC — sửa hết các lỗi này, "
                    + "giữ nguyên phần đã đạt:\n").append(defects.trim()).append("\n\n");
        }
        sb.append("YÊU CẦU KẾT QUẢ:\n")
                .append("- Gửi file kết quả đính kèm trong câu trả lời (file thật, "
                        + "không chỉ mô tả). Nếu nhiệm vụ không tạo file, ghi rõ "
                        + "\"Không có file kết quả\" và trình bày kết quả đầy đủ trong tin nhắn.\n")
                .append("- Tự đối chiếu từng mục checklist trước khi gửi.\n")
                .append("- Cuối câu trả lời ghi tóm tắt ngắn: đã làm gì, file kết quả tên gì.\n")
                .append("- Dòng cuối cùng của câu trả lời ghi đúng nguyên văn: ")
                .append(completionMarker(token)).append('\n');
        return sb.toString();
    }

    public static String kiemPrompt(String workflowName, String task,
                                    List<String> checklist, List<String> resultNames,
                                    int round, int maxRounds, String token) {
        StringBuilder sb = new StringBuilder();
        sb.append("[Đội Muse phối hợp · Bước KIỂM CHÉO · vòng ").append(round)
                .append('/').append(Math.max(1, maxRounds)).append("]\n");
        sb.append("Quy trình: ").append(safe(workflowName)).append('\n');
        sb.append("Bạn là Muse KIỂM CHÉO độc lập. Muse LÀM vừa nộp kết quả; "
                + "hãy kiểm tra nghiêm túc, không nể nang.\n\n");
        sb.append("NHIỆM VỤ GỐC:\n").append(safe(task)).append("\n\n");
        sb.append("CHECKLIST CHẤT LƯỢNG (chấm từng mục):\n")
                .append(formatChecklist(checklist)).append("\n\n");
        sb.append("FILE KẾT QUẢ đính kèm tin nhắn này: ")
                .append(joinNames(resultNames)).append("\n\n");
        sb.append("CÁCH TRẢ LỜI (bắt buộc đúng định dạng để máy đọc được):\n")
                .append("- Dòng đầu tiên của câu trả lời ghi đúng một trong hai: "
                        + "ĐẠT (khi mọi mục checklist đều đạt) hoặc CHƯA ĐẠT "
                        + "(khi còn bất kỳ mục nào chưa đạt). Không ghi gì khác trên dòng đó.\n")
                .append("- Sau đó chấm từng mục checklist: đạt hay chưa, bằng chứng cụ thể.\n")
                .append("- Nếu chưa đạt: liệt kê từng lỗi cụ thể, vị trí, và cách sửa "
                        + "để Muse LÀM sửa đúng chỗ.\n")
                .append("- Dòng cuối cùng của câu trả lời ghi đúng nguyên văn một trong hai dòng: ")
                .append(verdictMarker(token, true)).append(" hoặc ")
                .append(verdictMarker(token, false)).append('\n');
        return sb.toString();
    }

    public static String chotPrompt(String workflowName, String task,
                                    List<String> checklist, List<String> resultNames,
                                    String verdictSummary, String remainingDefects,
                                    String token) {
        StringBuilder sb = new StringBuilder();
        sb.append("[Đội Muse phối hợp · Bước CHỐT FINAL]\n");
        sb.append("Quy trình: ").append(safe(workflowName)).append('\n');
        sb.append("Bạn là Muse CHỐT FINAL: hoàn thiện bản cuối cùng và viết báo cáo.\n\n");
        sb.append("NHIỆM VỤ GỐC:\n").append(safe(task)).append("\n\n");
        sb.append("CHECKLIST CHẤT LƯỢNG:\n").append(formatChecklist(checklist)).append("\n\n");
        sb.append("FILE KẾT QUẢ MỚI NHẤT đính kèm tin nhắn này: ")
                .append(joinNames(resultNames)).append("\n\n");
        if (verdictSummary != null && !verdictSummary.trim().isEmpty()) {
            sb.append("KẾT QUẢ KIỂM CHÉO: ").append(verdictSummary.trim()).append("\n\n");
        }
        if (remainingDefects != null && !remainingDefects.trim().isEmpty()) {
            sb.append("LỖI CÒN LẠI (nếu sửa được thì sửa trong bản final, "
                    + "nếu không thì ghi rõ trong báo cáo):\n")
                    .append(remainingDefects.trim()).append("\n\n");
        }
        sb.append("YÊU CẦU:\n")
                .append("- Gửi file final đính kèm trong câu trả lời (file thật). "
                        + "Nếu không có file, ghi rõ \"Không có file final\".\n")
                .append("- Viết báo cáo ngắn: kết quả cuối, đối chiếu checklist, "
                        + "điểm còn hạn chế (nếu có).\n")
                .append("- Dòng cuối cùng của câu trả lời ghi đúng nguyên văn: ")
                .append(completionMarker(token)).append('\n');
        return sb.toString();
    }

    /** Final report text stored in-app and optionally sent to the destination chat. */
    public static String reportText(String workflowName, String task,
                                    int roundsUsed, int maxRounds, String verdictSummary,
                                    List<String> finalFileNames, String chotSummary,
                                    String remainingDefects) {
        StringBuilder sb = new StringBuilder();
        sb.append("BÁO CÁO FINAL · Đội Muse phối hợp\n");
        sb.append("Quy trình: ").append(safe(workflowName)).append('\n');
        sb.append("Nhiệm vụ: ").append(safe(task)).append('\n');
        sb.append("Vòng kiểm chéo đã chạy: ").append(roundsUsed)
                .append('/').append(Math.max(1, maxRounds)).append('\n');
        if (verdictSummary != null && !verdictSummary.trim().isEmpty()) {
            sb.append("Kiểm chéo: ").append(verdictSummary.trim()).append('\n');
        }
        sb.append("File final: ").append(joinNames(finalFileNames)).append('\n');
        if (remainingDefects != null && !remainingDefects.trim().isEmpty()) {
            sb.append("\nLỗi còn lại chưa sửa hết:\n")
                    .append(tail(remainingDefects, 1500)).append('\n');
        }
        if (chotSummary != null && !chotSummary.trim().isEmpty()) {
            sb.append("\nNội dung Chốt final:\n")
                    .append(tail(chotSummary, 4000)).append('\n');
        }
        sb.append("\nLưu ý: quy trình chạy tự động qua giao diện web Muse; "
                + "kết luận kiểm chéo và file thu về là best-effort, "
                + "Ha nên xem lại bản final trước khi dùng chính thức.");
        return sb.toString();
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    // ---------- wakeup schedule math ----------

    /**
     * Next wakeup strictly after {@code afterMillis}, or 0 if none.
     * REPEAT_ONCE with dateMillis &gt; 0: that date at HH:mm (0 if past).
     * REPEAT_ONCE without date: next HH:mm (today if ahead, else tomorrow).
     * REPEAT_WEEKDAYS: Mon..Fri only.
     */
    public static long nextWakeup(int repeat, int hour, int minute,
                                  long dateMillis, long afterMillis) {
        int h = Math.max(0, Math.min(23, hour));
        int m = Math.max(0, Math.min(59, minute));
        if (repeat == REPEAT_ONCE && dateMillis > 0) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(dateMillis);
            c.set(Calendar.HOUR_OF_DAY, h);
            c.set(Calendar.MINUTE, m);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            return c.getTimeInMillis() > afterMillis ? c.getTimeInMillis() : 0;
        }
        Calendar base = Calendar.getInstance();
        base.setTimeInMillis(afterMillis);
        for (int addDays = 0; addDays < 8; addDays++) {
            Calendar c = (Calendar) base.clone();
            c.add(Calendar.DAY_OF_YEAR, addDays);
            c.set(Calendar.HOUR_OF_DAY, h);
            c.set(Calendar.MINUTE, m);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            if (c.getTimeInMillis() <= afterMillis) continue;
            if (repeat == REPEAT_WEEKDAYS) {
                int dow = c.get(Calendar.DAY_OF_WEEK);
                if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) continue;
            }
            return c.getTimeInMillis();
        }
        return 0;
    }

    /** Occurrence key of one wakeup firing (idempotency, like Jobs). */
    public static String wakeupKey(long workflowId, long scheduledTime) {
        return workflowId + "@" + scheduledTime;
    }

    /** Clamp user-entered pacing/round values to sane bounds. */
    public static int clampRounds(int rounds) {
        return Math.max(1, Math.min(5, rounds));
    }

    public static int clampDelayMinutes(int minutes) {
        return Math.max(0, Math.min(120, minutes));
    }
}
