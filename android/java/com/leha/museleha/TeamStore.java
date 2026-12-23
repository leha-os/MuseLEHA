package com.leha.museleha;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * TEAM MUSE COORDINATION MODE storage + run driver.
 *
 * Workflows persist in filesDir/team.json (org.json, atomic tmp+rename via
 * Store.writeJson, same pattern as jobs.json). Input files are copied to
 * files/team/<id>/in/, collected result/final files to
 * files/team/<id>/out/<runId>/<step>-r<round>/.
 *
 * Driver: startRun -> dispatchStep (alarm after pacing delay, or now) ->
 * AccountService sends prompt+attachments in that account's own process,
 * waits for the reply, captures page text -> onStepFinished collects
 * auto-downloaded files, parses the verdict (TeamEngine), transitions.
 * Every step execution has a persisted key (runId:step:round) in
 * dispatchedKeys/completedKeys: re-entry, alarm retry or boot can never
 * double-send the same step. A step that was dispatched but never
 * reported back is failed by the watchdog, never silently re-sent.
 *
 * Attachment mirroring: AttachProvider only serves files/jobs/, so step
 * attachments are mirrored to files/jobs/team-<id>-<step>/ for the upload
 * file chooser and deleted when the step finishes. Canonical copies stay
 * under files/team/. (Widening AttachProvider to team/ would remove the
 * mirror; it is outside this change's file ownership.)
 *
 * Multi-process note: team.json is written by the main process
 * (TeamActivity, alarms) and by account processes (step completion).
 * Like jobs.json, writes are load-modify-save with atomic rename and
 * in-process synchronization; the persisted step keys make the worst
 * case a duplicated log line, not a duplicated send.
 */
public final class TeamStore {
    private TeamStore() {}

    public static final String EXTRA_TEAM_ID = "teamWorkflowId";
    public static final String EXTRA_TEAM_KIND = "teamKind"; // wakeup|step|watchdog
    public static final String EXTRA_TEAM_STEP_KEY = "teamStepKey";
    public static final String KIND_WAKEUP = "wakeup";
    public static final String KIND_STEP = "step";
    public static final String KIND_WATCHDOG = "watchdog";

    private static final long GRACE_MS = 2L * 60 * 60 * 1000; // missed wakeup
    private static final long WATCHDOG_MS = 35L * 60 * 1000;
    private static final int MAX_LOG = 200;
    private static final int MAX_HISTORY = 50;
    private static final int MAX_BUSY_RETRIES = 15;

    // ---------- entities ----------

    /** One role assignment: one account (1 account = 1 Muse). Legacy
     *  chatUrl/chatLabel in old workflows are read but ignored. */
    public static final class Role {
        public int slot;              // 1..15, 0 = none (report in-app only)
        public String chatUrl = "";   // "" = account default chat
        public String chatLabel = ""; // human label for UI

        public Role() {}
        public Role(int slot, String chatUrl, String chatLabel) {
            this.slot = slot;
            this.chatUrl = chatUrl == null ? "" : chatUrl;
            this.chatLabel = chatLabel == null ? "" : chatLabel;
        }
    }

    public static final class TeamFile {
        public String name = "";
        public String stored = ""; // relative to filesDir
        public long size;

        public File file(Context ctx) {
            return new File(ctx.getFilesDir(), stored);
        }
    }

    public static final class LogEntry {
        public long time;
        public String text = "";
    }

    public static final class RunRecord {
        public String runId = "";
        public long startedAt;
        public long finishedAt;
        public String outcome = ""; // Hoàn tất / Lỗi / Bỏ lỡ...
        public int rounds;
        public String summary = "";
    }

    public static final class Workflow {
        public long id;
        public String name = "";
        public String task = "";
        public final List<String> checklist = new ArrayList<>();
        public Role lam = new Role();
        public Role kiem = new Role();
        public Role chot = new Role();
        public Role reportDest = new Role(); // slot 0 = in-app only
        // Wakeup schedule.
        public boolean wakeupEnabled;
        public int hour = 8;
        public int minute = 0;
        public int repeat = TeamEngine.REPEAT_DAILY;
        public long dateMillis;       // REPEAT_ONCE exact date, 0 = next HH:mm
        public long nextWakeup;
        public String lastWakeupKey = "";
        // Files + limits.
        public final List<TeamFile> inputFiles = new ArrayList<>();
        public int maxRounds = TeamEngine.DEFAULT_MAX_ROUNDS;
        public int delayMinutes = TeamEngine.DEFAULT_DELAY_MINUTES;
        public boolean approvalGate = true; // Bạn duyệt trước khi gửi ra ngoài
        public boolean paused;
        // Run state.
        public String status = TeamEngine.ST_IDLE;
        public String currentStep = "";
        public int currentRound;
        public String runId = "";
        public long runStartedAt;
        public String currentStepKey = "";
        public String pendingStepKey = "";   // scheduled/held, not yet sent
        public long pendingAt;
        public String executingStepKey = ""; // sent to service, awaiting result
        public long stepStartedAt;
        public final List<String> dispatchedKeys = new ArrayList<>();
        public final List<String> completedKeys = new ArrayList<>();
        public int captureAttempts;
        public int busyAttempts;
        public String serviceClaimedKey = ""; // step key a service already took
        public String captureToken = "";
        public String lastVerdict = "";      // ĐẠT / CHƯA ĐẠT / ""
        public String lastDefects = "";
        public String verdictSummary = "";   // one line per round
        public final List<TeamFile> resultFiles = new ArrayList<>();
        public final List<TeamFile> finalFiles = new ArrayList<>();
        public String lamSummary = "";
        public String kiemSummary = "";
        public String chotSummary = "";
        public String pendingReport = "";    // waiting for Bạn approval
        public String lastReport = "";
        public String errorReason = "";
        public long createdAt;
        public long updatedAt;
        public final List<LogEntry> log = new ArrayList<>();
        public final List<RunRecord> history = new ArrayList<>();

        public Role roleForStep(String step) {
            if (TeamEngine.STEP_LAM.equals(step)) return lam;
            if (TeamEngine.STEP_KIEM.equals(step)
                    || TeamEngine.STEP_CAPTURE.equals(step)) return kiem;
            if (TeamEngine.STEP_CHOT.equals(step)) return chot;
            if (TeamEngine.STEP_REPORT.equals(step)) return reportDest;
            return lam;
        }

        public boolean isRunning() {
            return TeamEngine.ST_RUNNING.equals(status)
                    || TeamEngine.ST_WAIT_APPROVAL.equals(status);
        }

        public String statusLabel() {
            return TeamEngine.statusLabel(status, currentStep, currentRound, maxRounds);
        }

        public String timeLabel() {
            return String.format(Locale.ROOT, "%02d:%02d", hour, minute);
        }
    }

    // ---------- persistence ----------

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), "team.json");
    }

    public static File workflowDir(Context ctx, long id) {
        return new File(ctx.getFilesDir(), "team/" + id);
    }

    public static File inputDir(Context ctx, long id) {
        return new File(workflowDir(ctx, id), "in");
    }

    public static synchronized List<Workflow> loadAll(Context ctx) {
        List<Workflow> out = new ArrayList<>();
        JSONObject root = Store.readJson(file(ctx));
        JSONArray arr = root != null ? root.optJSONArray("workflows") : null;
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Workflow w = fromJson(o);
            if (w.id != 0) out.add(w);
        }
        return out;
    }

    public static synchronized Workflow find(Context ctx, long id) {
        for (Workflow w : loadAll(ctx)) if (w.id == id) return w;
        return null;
    }

    public static synchronized void saveAll(Context ctx, List<Workflow> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Workflow w : list) arr.put(toJson(w));
            JSONObject root = new JSONObject();
            root.put("workflows", arr);
            Store.writeJson(file(ctx), root);
        } catch (Exception ignored) {
        }
    }

    /** Persist one workflow (insert or replace), stamp updatedAt. */
    public static synchronized void upsert(Context ctx, Workflow wf) {
        wf.updatedAt = System.currentTimeMillis();
        List<Workflow> all = loadAll(ctx);
        boolean replaced = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id == wf.id) {
                all.set(i, wf);
                replaced = true;
                break;
            }
        }
        if (!replaced) all.add(wf);
        saveAll(ctx, all);
    }

    /**
     * Save from the editor: recompute + (re)schedule the wakeup alarm.
     * Returns an error message for the UI, or null when saved.
     */
    public static String saveFromEditor(Context ctx, Workflow draft) {
        String error = validate(ctx, draft);
        if (error != null) return error;
        // Merge editor fields onto the stored workflow so saving an edit
        // while a run is in flight never overwrites run state/log/keys.
        Workflow stored = find(ctx, draft.id);
        Workflow wf = stored != null ? stored : draft;
        if (stored != null) {
            wf.name = draft.name;
            wf.task = draft.task;
            wf.checklist.clear();
            wf.checklist.addAll(draft.checklist);
            wf.lam = draft.lam;
            wf.kiem = draft.kiem;
            wf.chot = draft.chot;
            wf.reportDest = draft.reportDest;
            wf.wakeupEnabled = draft.wakeupEnabled;
            wf.hour = draft.hour;
            wf.minute = draft.minute;
            wf.repeat = draft.repeat;
            wf.dateMillis = draft.dateMillis;
            wf.inputFiles.clear();
            wf.inputFiles.addAll(draft.inputFiles);
            wf.maxRounds = draft.maxRounds;
            wf.delayMinutes = draft.delayMinutes;
            wf.approvalGate = draft.approvalGate;
            if (wf.isRunning()) {
                addLog(wf, "Bạn sửa quy trình khi đang chạy; thay đổi áp dụng "
                        + "từ bước kế tiếp.");
            }
        }
        wf.maxRounds = TeamEngine.clampRounds(wf.maxRounds);
        wf.delayMinutes = TeamEngine.clampDelayMinutes(wf.delayMinutes);
        if (wf.wakeupEnabled) {
            wf.nextWakeup = TeamEngine.nextWakeup(wf.repeat, wf.hour, wf.minute,
                    wf.dateMillis, System.currentTimeMillis());
            if (wf.nextWakeup <= 0) {
                return "Giờ đánh thức đã qua. Chọn ngày giờ trong tương lai.";
            }
        } else {
            wf.nextWakeup = 0;
        }
        upsert(ctx, wf);
        Scheduler.scheduleTeamWakeup(ctx, wf);
        return null;
    }

    /** Config validation shared by editor + run start. Null = OK. */
    public static String validate(Context ctx, Workflow wf) {
        if (wf.name == null || wf.name.trim().isEmpty()) {
            return "Chưa đặt tên quy trình.";
        }
        if (wf.task == null || wf.task.trim().isEmpty()) {
            return "Chưa ghi nhiệm vụ.";
        }
        if (wf.checklist.isEmpty()) {
            return "Checklist trống: ghi ít nhất 1 tiêu chí, mỗi dòng một tiêu chí.";
        }
        String[] roleNames = {"Làm", "Kiểm chéo", "Chốt final"};
        Role[] roles = {wf.lam, wf.kiem, wf.chot};
        for (int i = 0; i < roles.length; i++) {
            if (roles[i] == null || roles[i].slot < 1 || roles[i].slot > Store.SLOTS) {
                return "Chưa chọn tài khoản cho vai " + roleNames[i] + ".";
            }
            if (!Store.loadAccount(ctx, roles[i].slot).used()) {
                return "Tài khoản vai " + roleNames[i] + " (ô " + roles[i].slot
                        + ") chưa được đặt tên/sử dụng. Mở tài khoản đó đăng nhập trước.";
            }
        }
        if (wf.reportDest != null && wf.reportDest.slot > 0
                && !Store.loadAccount(ctx, wf.reportDest.slot).used()) {
            return "Tài khoản nhận báo cáo (ô " + wf.reportDest.slot
                    + ") chưa được đặt tên/sử dụng.";
        }
        return null;
    }

    /** Pause (never run) workflows that used a deleted account slot. */
    public static synchronized int pauseForDeletedSlot(Context ctx, int slot) {
        List<Workflow> all = loadAll(ctx);
        int n = 0;
        for (Workflow wf : all) {
            if (wf.lam.slot == slot || wf.kiem.slot == slot
                    || wf.chot.slot == slot || wf.reportDest.slot == slot) {
                wf.paused = true;
                wf.wakeupEnabled = false;
                wf.nextWakeup = 0;
                Scheduler.cancelTeamAlarms(ctx, wf);
                addLog(wf, "Tạm dừng: tài khoản ô " + slot + " đã bị xoá.");
                n++;
            }
        }
        if (n > 0) saveAll(ctx, all);
        return n;
    }

    public static synchronized void deleteWorkflow(Context ctx, long id) {
        Workflow wf = find(ctx, id);
        if (wf != null) Scheduler.cancelTeamAlarms(ctx, wf);
        List<Workflow> all = loadAll(ctx);
        all.removeIf(w -> w.id == id);
        saveAll(ctx, all);
        Backup.deleteRecursively(workflowDir(ctx, id));
        // Attachment mirrors of any in-flight step.
        File jobsDir = new File(ctx.getFilesDir(), "jobs");
        File[] mirrors = jobsDir.listFiles(
                (dir, name) -> name.startsWith("team-" + id + "-"));
        if (mirrors != null) {
            for (File mirror : mirrors) Backup.deleteRecursively(mirror);
        }
    }

    /**
     * Claim a step for service execution. Returns false when a service
     * already took this exact step (e.g. intent redelivered after process
     * death): the caller must then only capture, never re-send the prompt.
     */
    public static synchronized boolean claimStepService(Context ctx, long id,
                                                        String stepKey) {
        Workflow wf = find(ctx, id);
        if (wf == null) return false;
        if (stepKey.equals(wf.serviceClaimedKey)) return false;
        wf.serviceClaimedKey = stepKey;
        upsert(ctx, wf);
        return true;
    }

    private static JSONObject roleJson(Role r) throws Exception {
        JSONObject o = new JSONObject();
        o.put("slot", r == null ? 0 : r.slot);
        o.put("chatUrl", r == null ? "" : r.chatUrl);
        o.put("chatLabel", r == null ? "" : r.chatLabel);
        return o;
    }

    private static Role roleFromJson(JSONObject o) {
        Role r = new Role();
        if (o != null) {
            r.slot = o.optInt("slot", 0);
            r.chatUrl = o.optString("chatUrl", "");
            r.chatLabel = o.optString("chatLabel", "");
        }
        return r;
    }

    private static JSONArray filesJson(List<TeamFile> files) throws Exception {
        JSONArray arr = new JSONArray();
        for (TeamFile f : files) {
            JSONObject o = new JSONObject();
            o.put("name", f.name);
            o.put("stored", f.stored);
            o.put("size", f.size);
            arr.put(o);
        }
        return arr;
    }

    private static void filesFromJson(JSONArray arr, List<TeamFile> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            TeamFile f = new TeamFile();
            f.name = o.optString("name", "");
            f.stored = o.optString("stored", "");
            f.size = o.optLong("size", 0);
            if (!f.stored.isEmpty()) out.add(f);
        }
    }

    private static JSONArray stringsJson(List<String> values) {
        JSONArray arr = new JSONArray();
        for (String v : values) arr.put(v);
        return arr;
    }

    private static void stringsFromJson(JSONArray arr, List<String> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) out.add(arr.optString(i, ""));
    }

    private static JSONObject toJson(Workflow w) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", w.id);
        o.put("name", w.name);
        o.put("task", w.task);
        o.put("checklist", stringsJson(w.checklist));
        o.put("lam", roleJson(w.lam));
        o.put("kiem", roleJson(w.kiem));
        o.put("chot", roleJson(w.chot));
        o.put("reportDest", roleJson(w.reportDest));
        o.put("wakeupEnabled", w.wakeupEnabled);
        o.put("hour", w.hour);
        o.put("minute", w.minute);
        o.put("repeat", w.repeat);
        o.put("dateMillis", w.dateMillis);
        o.put("nextWakeup", w.nextWakeup);
        o.put("lastWakeupKey", w.lastWakeupKey);
        o.put("inputFiles", filesJson(w.inputFiles));
        o.put("maxRounds", w.maxRounds);
        o.put("delayMinutes", w.delayMinutes);
        o.put("approvalGate", w.approvalGate);
        o.put("paused", w.paused);
        o.put("status", w.status);
        o.put("currentStep", w.currentStep);
        o.put("currentRound", w.currentRound);
        o.put("runId", w.runId);
        o.put("runStartedAt", w.runStartedAt);
        o.put("currentStepKey", w.currentStepKey);
        o.put("pendingStepKey", w.pendingStepKey);
        o.put("pendingAt", w.pendingAt);
        o.put("executingStepKey", w.executingStepKey);
        o.put("stepStartedAt", w.stepStartedAt);
        o.put("dispatchedKeys", stringsJson(w.dispatchedKeys));
        o.put("completedKeys", stringsJson(w.completedKeys));
        o.put("captureAttempts", w.captureAttempts);
        o.put("busyAttempts", w.busyAttempts);
        o.put("serviceClaimedKey", w.serviceClaimedKey);
        o.put("captureToken", w.captureToken);
        o.put("lastVerdict", w.lastVerdict);
        o.put("lastDefects", w.lastDefects);
        o.put("verdictSummary", w.verdictSummary);
        o.put("resultFiles", filesJson(w.resultFiles));
        o.put("finalFiles", filesJson(w.finalFiles));
        o.put("lamSummary", w.lamSummary);
        o.put("kiemSummary", w.kiemSummary);
        o.put("chotSummary", w.chotSummary);
        o.put("pendingReport", w.pendingReport);
        o.put("lastReport", w.lastReport);
        o.put("errorReason", w.errorReason);
        o.put("createdAt", w.createdAt);
        o.put("updatedAt", w.updatedAt);
        JSONArray log = new JSONArray();
        for (LogEntry e : w.log) {
            JSONObject eo = new JSONObject();
            eo.put("time", e.time);
            eo.put("text", e.text);
            log.put(eo);
        }
        o.put("log", log);
        JSONArray hist = new JSONArray();
        for (RunRecord r : w.history) {
            JSONObject ro = new JSONObject();
            ro.put("runId", r.runId);
            ro.put("startedAt", r.startedAt);
            ro.put("finishedAt", r.finishedAt);
            ro.put("outcome", r.outcome);
            ro.put("rounds", r.rounds);
            ro.put("summary", r.summary);
            hist.put(ro);
        }
        o.put("history", hist);
        return o;
    }

    private static Workflow fromJson(JSONObject o) {
        Workflow w = new Workflow();
        w.id = o.optLong("id");
        w.name = o.optString("name", "");
        w.task = o.optString("task", "");
        stringsFromJson(o.optJSONArray("checklist"), w.checklist);
        w.lam = roleFromJson(o.optJSONObject("lam"));
        w.kiem = roleFromJson(o.optJSONObject("kiem"));
        w.chot = roleFromJson(o.optJSONObject("chot"));
        w.reportDest = roleFromJson(o.optJSONObject("reportDest"));
        w.wakeupEnabled = o.optBoolean("wakeupEnabled", false);
        w.hour = o.optInt("hour", 8);
        w.minute = o.optInt("minute", 0);
        w.repeat = o.optInt("repeat", TeamEngine.REPEAT_DAILY);
        w.dateMillis = o.optLong("dateMillis", 0);
        w.nextWakeup = o.optLong("nextWakeup", 0);
        w.lastWakeupKey = o.optString("lastWakeupKey", "");
        filesFromJson(o.optJSONArray("inputFiles"), w.inputFiles);
        w.maxRounds = TeamEngine.clampRounds(
                o.optInt("maxRounds", TeamEngine.DEFAULT_MAX_ROUNDS));
        w.delayMinutes = TeamEngine.clampDelayMinutes(
                o.optInt("delayMinutes", TeamEngine.DEFAULT_DELAY_MINUTES));
        w.approvalGate = o.optBoolean("approvalGate", true);
        w.paused = o.optBoolean("paused", false);
        w.status = o.optString("status", TeamEngine.ST_IDLE);
        w.currentStep = o.optString("currentStep", "");
        w.currentRound = o.optInt("currentRound", 0);
        w.runId = o.optString("runId", "");
        w.runStartedAt = o.optLong("runStartedAt", 0);
        w.currentStepKey = o.optString("currentStepKey", "");
        w.pendingStepKey = o.optString("pendingStepKey", "");
        w.pendingAt = o.optLong("pendingAt", 0);
        w.executingStepKey = o.optString("executingStepKey", "");
        w.stepStartedAt = o.optLong("stepStartedAt", 0);
        stringsFromJson(o.optJSONArray("dispatchedKeys"), w.dispatchedKeys);
        stringsFromJson(o.optJSONArray("completedKeys"), w.completedKeys);
        w.captureAttempts = o.optInt("captureAttempts", 0);
        w.busyAttempts = o.optInt("busyAttempts", 0);
        w.serviceClaimedKey = o.optString("serviceClaimedKey", "");
        w.captureToken = o.optString("captureToken", "");
        w.lastVerdict = o.optString("lastVerdict", "");
        w.lastDefects = o.optString("lastDefects", "");
        w.verdictSummary = o.optString("verdictSummary", "");
        filesFromJson(o.optJSONArray("resultFiles"), w.resultFiles);
        filesFromJson(o.optJSONArray("finalFiles"), w.finalFiles);
        w.lamSummary = o.optString("lamSummary", "");
        w.kiemSummary = o.optString("kiemSummary", "");
        w.chotSummary = o.optString("chotSummary", "");
        w.pendingReport = o.optString("pendingReport", "");
        w.lastReport = o.optString("lastReport", "");
        w.errorReason = o.optString("errorReason", "");
        w.createdAt = o.optLong("createdAt", 0);
        w.updatedAt = o.optLong("updatedAt", 0);
        JSONArray log = o.optJSONArray("log");
        if (log != null) {
            for (int i = 0; i < log.length(); i++) {
                JSONObject eo = log.optJSONObject(i);
                if (eo == null) continue;
                LogEntry e = new LogEntry();
                e.time = eo.optLong("time");
                e.text = eo.optString("text", "");
                w.log.add(e);
            }
        }
        JSONArray hist = o.optJSONArray("history");
        if (hist != null) {
            for (int i = 0; i < hist.length(); i++) {
                JSONObject ro = hist.optJSONObject(i);
                if (ro == null) continue;
                RunRecord r = new RunRecord();
                r.runId = ro.optString("runId", "");
                r.startedAt = ro.optLong("startedAt", 0);
                r.finishedAt = ro.optLong("finishedAt", 0);
                r.outcome = ro.optString("outcome", "");
                r.rounds = ro.optInt("rounds", 0);
                r.summary = ro.optString("summary", "");
                w.history.add(r);
            }
        }
        return w;
    }

    // ---------- log / history helpers ----------

    static void addLog(Workflow wf, String text) {
        LogEntry e = new LogEntry();
        e.time = System.currentTimeMillis();
        e.text = text == null ? "" : text;
        wf.log.add(0, e);
        while (wf.log.size() > MAX_LOG) wf.log.remove(wf.log.size() - 1);
    }

    private static void addHistory(Workflow wf, String outcome, String summary) {
        RunRecord r = new RunRecord();
        r.runId = wf.runId;
        r.startedAt = wf.runStartedAt;
        r.finishedAt = System.currentTimeMillis();
        r.outcome = outcome;
        r.rounds = wf.currentRound;
        r.summary = summary == null ? "" : TeamEngine.tail(summary, 500);
        wf.history.add(0, r);
        while (wf.history.size() > MAX_HISTORY) {
            wf.history.remove(wf.history.size() - 1);
        }
    }

    private static String when(long millis) {
        return new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                .format(new Date(millis));
    }

    // ---------- input files ----------

    /** Copy a picked file into files/team/<id>/in/. Null on failure. */
    public static TeamFile copyInputFile(Context ctx, long workflowId, Uri uri) {
        try {
            String name = null;
            try (Cursor c = ctx.getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (ni >= 0) name = c.getString(ni);
                }
            }
            if (name == null || name.trim().isEmpty()) {
                name = "file-" + System.currentTimeMillis();
            }
            name = name.replaceAll("[\\/:*?\"<>|]", "_");
            File dir = inputDir(ctx, workflowId);
            if (!dir.mkdirs() && !dir.isDirectory()) return null;
            File dest = uniqueFile(dir, name);
            long copied = 0;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(dest)) {
                if (in == null) return null;
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = in.read(buf)) >= 0) {
                    if (r > 0) {
                        out.write(buf, 0, r);
                        copied += r;
                    }
                }
            }
            TeamFile f = new TeamFile();
            f.name = dest.getName();
            f.stored = "team/" + workflowId + "/in/" + dest.getName();
            f.size = copied;
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    public static void deleteTeamFile(Context ctx, TeamFile f) {
        if (f != null) f.file(ctx).delete();
    }

    private static File uniqueFile(File dir, String name) {
        File dest = new File(dir, name);
        int n = 1;
        while (dest.exists()) {
            int dot = name.lastIndexOf('.');
            String base = dot > 0 ? name.substring(0, dot) : name;
            String ext = dot > 0 ? name.substring(dot) : "";
            dest = new File(dir, base + " (" + (++n) + ")" + ext);
        }
        return dest;
    }

    // ---------- run driver ----------

    /**
     * Start a new run (run-now or wakeup). Returns an error message, or
     * null when the run started. A workflow already running is never
     * double-started.
     */
    public static synchronized String startRun(Context ctx, long id, String trigger) {
        Workflow wf = find(ctx, id);
        if (wf == null) return "Không tìm thấy quy trình.";
        if (wf.isRunning()) {
            addLog(wf, "Bỏ qua lệnh chạy (" + trigger + "): quy trình đang "
                    + wf.statusLabel() + ".");
            upsert(ctx, wf);
            return "Quy trình đang chạy (" + wf.statusLabel() + "), không chạy trùng.";
        }
        String error = validate(ctx, wf);
        if (error != null) {
            wf.status = TeamEngine.ST_ERROR;
            wf.errorReason = error;
            addLog(wf, "Không chạy được (" + trigger + "): " + error);
            upsert(ctx, wf);
            Notify.showTeam(ctx, wf.id, "Đội Muse không chạy được · " + wf.name, error);
            return error;
        }
        wf.runId = "r" + System.currentTimeMillis();
        wf.runStartedAt = System.currentTimeMillis();
        wf.currentRound = 1;
        wf.status = TeamEngine.ST_RUNNING;
        wf.paused = false;
        wf.errorReason = "";
        wf.lastVerdict = "";
        wf.lastDefects = "";
        wf.verdictSummary = "";
        wf.resultFiles.clear();
        wf.finalFiles.clear();
        wf.lamSummary = "";
        wf.kiemSummary = "";
        wf.chotSummary = "";
        wf.pendingReport = "";
        wf.captureAttempts = 0;
        wf.busyAttempts = 0;
        wf.dispatchedKeys.clear();
        wf.completedKeys.clear();
        addLog(wf, "Bắt đầu chạy (" + trigger + ") · Làm: "
                + accountName(ctx, wf.lam.slot) + " · Kiểm chéo: "
                + accountName(ctx, wf.kiem.slot) + " · Chốt final: "
                + accountName(ctx, wf.chot.slot) + " · tối đa " + wf.maxRounds
                + " vòng kiểm chéo, nghỉ " + wf.delayMinutes + " phút giữa các bước.");
        upsert(ctx, wf);
        dispatchStep(ctx, wf, TeamEngine.STEP_LAM, 1, 0);
        return null;
    }

    private static String accountName(Context ctx, int slot) {
        return slot >= 1 && slot <= Store.SLOTS
                ? Store.loadAccount(ctx, slot).displayName() : "—";
    }

    /**
     * Queue one step: persist pending key, then either execute now or arm
     * the pacing alarm. No-op when the step key already ran (idempotent).
     */
    static synchronized void dispatchStep(Context ctx, Workflow wf, String step,
                                          int round, int delayMinutes) {
        String key = TeamEngine.stepKey(wf.runId, step, round);
        if (wf.completedKeys.contains(key) || wf.dispatchedKeys.contains(key)
                || key.equals(wf.pendingStepKey)) {
            addLog(wf, "Bỏ qua bước trùng " + TeamEngine.stepLabel(step)
                    + " vòng " + round + " (đã gửi/đã xong, không gửi lại).");
            upsert(ctx, wf);
            return;
        }
        wf.currentStep = step;
        wf.currentRound = round;
        wf.currentStepKey = key;
        wf.pendingStepKey = key;
        wf.pendingAt = System.currentTimeMillis()
                + Math.max(0, delayMinutes) * 60_000L;
        if (wf.paused) {
            wf.status = TeamEngine.ST_PAUSED;
            addLog(wf, "Đang tạm dừng: giữ bước " + TeamEngine.stepLabel(step)
                    + " vòng " + round + ", chưa gửi.");
            upsert(ctx, wf);
            return;
        }
        wf.status = TeamEngine.ST_RUNNING;
        if (delayMinutes > 0) {
            addLog(wf, "Nghỉ " + delayMinutes + " phút rồi tới bước "
                    + TeamEngine.stepLabel(step) + " vòng " + round
                    + " (lúc " + when(wf.pendingAt) + ").");
            upsert(ctx, wf);
            Scheduler.scheduleTeamStepAlarm(ctx, wf, wf.pendingAt);
        } else {
            upsert(ctx, wf);
            executePendingStep(ctx, wf.id, key);
        }
    }

    /**
     * Send the pending step to its account service. Called by the pacing
     * alarm, run-now, resume and boot catch-up. Marks the key dispatched
     * before starting the service so no path can send it twice.
     */
    public static synchronized void executePendingStep(Context ctx, long id,
                                                       String stepKey) {
        Workflow wf = find(ctx, id);
        if (wf == null) return;
        if (!stepKey.equals(wf.pendingStepKey)) return; // stale alarm
        if (wf.completedKeys.contains(stepKey)) return;
        if (wf.paused) {
            wf.status = TeamEngine.ST_PAUSED;
            upsert(ctx, wf);
            return;
        }
        if (wf.dispatchedKeys.contains(stepKey)) return; // already sent
        Role role = wf.roleForStep(wf.currentStep);
        if (role == null || role.slot < 1 || role.slot > Store.SLOTS) {
            failRun(ctx, wf, "Bước " + TeamEngine.stepLabel(wf.currentStep)
                    + " không có tài khoản hợp lệ.");
            return;
        }
        Store.Account account = Store.loadAccount(ctx, role.slot);
        if (!account.autoDownload
                && !TeamEngine.STEP_REPORT.equals(wf.currentStep)) {
            addLog(wf, "Cảnh báo: tài khoản " + account.displayName()
                    + " đang TẮT tự tải tệp, file kết quả có thể không thu về được. "
                    + "Bật Tự tải tệp trong cài đặt tài khoản để thu file.");
        }
        wf.dispatchedKeys.add(stepKey);
        wf.executingStepKey = stepKey;
        wf.stepStartedAt = System.currentTimeMillis();
        wf.status = TeamEngine.ST_RUNNING;
        addLog(wf, "Gửi bước " + TeamEngine.stepLabel(wf.currentStep)
                + " vòng " + wf.currentRound + " tới " + account.displayName()
                + "…");
        upsert(ctx, wf);
        boolean started = Scheduler.startTeamStepService(ctx, role.slot, wf.id, stepKey);
        if (!started) {
            failRun(ctx, wf, "Không khởi động được dịch vụ nền của tài khoản "
                    + account.displayName() + " cho bước "
                    + TeamEngine.stepLabel(wf.currentStep)
                    + ". Hệ thống có thể chặn chạy nền: kiểm tra quyền báo thức "
                    + "chính xác và tắt tối ưu pin cho MuseLEHA.");
            return;
        }
        Scheduler.scheduleTeamWatchdog(ctx, wf,
                System.currentTimeMillis() + WATCHDOG_MS);
    }

    /** Service was busy with another job/step: prompt was NOT sent, retry. */
    public static synchronized void onStepBusy(Context ctx, long id, String stepKey) {
        Workflow wf = find(ctx, id);
        if (wf == null || !stepKey.equals(wf.executingStepKey)) return;
        wf.dispatchedKeys.remove(stepKey);
        wf.executingStepKey = "";
        wf.busyAttempts++;
        if (wf.busyAttempts > MAX_BUSY_RETRIES) {
            failRun(ctx, wf, "Tài khoản bận việc khác quá lâu ("
                    + MAX_BUSY_RETRIES + " lần thử), dừng quy trình. "
                    + "Chạy lại khi tài khoản rảnh.");
            return;
        }
        wf.pendingAt = System.currentTimeMillis() + 60_000L;
        addLog(wf, "Tài khoản đang bận việc khác, thử lại bước "
                + TeamEngine.stepLabel(wf.currentStep) + " sau 1 phút (lần "
                + wf.busyAttempts + ").");
        upsert(ctx, wf);
        Scheduler.scheduleTeamStepAlarm(ctx, wf, wf.pendingAt);
    }

    /**
     * Account service reports a step outcome. Collects files, parses the
     * verdict, transitions, schedules the next step after the pacing delay.
     */
    public static synchronized void onStepFinished(Context ctx, long id,
                                                   String stepKey, boolean success,
                                                   String capturedText, String error) {
        Workflow wf = find(ctx, id);
        if (wf == null) return;
        if (wf.completedKeys.contains(stepKey)) return; // duplicate report
        if (!stepKey.equals(wf.currentStepKey)) {
            addLog(wf, "Bỏ qua kết quả bước cũ không còn hiệu lực.");
            upsert(ctx, wf);
            return;
        }
        wf.completedKeys.add(stepKey);
        wf.executingStepKey = "";
        wf.pendingStepKey = "";
        wf.busyAttempts = 0;
        cleanupMirror(ctx, wf, stepKey);
        String step = wf.currentStep;
        int round = wf.currentRound;
        Role role = wf.roleForStep(step);
        if (!success) {
            failRun(ctx, wf, "Bước " + TeamEngine.stepLabel(step) + " vòng " + round
                    + " thất bại: " + (error == null || error.isEmpty()
                            ? "không rõ nguyên nhân" : error));
            return;
        }
        String captured = capturedText == null ? "" : capturedText;
        // Collect auto-downloaded result files for this step.
        if (!TeamEngine.STEP_REPORT.equals(step)
                && !TeamEngine.STEP_CAPTURE.equals(step) && role.slot > 0) {
            List<TeamFile> collected = collectDownloads(ctx, wf, role.slot,
                    wf.stepStartedAt, step, round);
            if (!collected.isEmpty()) {
                List<String> names = new ArrayList<>();
                for (TeamFile f : collected) names.add(f.name);
                addLog(wf, "Thu về " + collected.size() + " file từ bước "
                        + TeamEngine.stepLabel(step) + ": "
                        + TeamEngine.joinNames(names));
                if (TeamEngine.STEP_LAM.equals(step)) {
                    wf.resultFiles.clear();
                    wf.resultFiles.addAll(collected);
                } else if (TeamEngine.STEP_CHOT.equals(step)) {
                    wf.finalFiles.clear();
                    wf.finalFiles.addAll(collected);
                } else { // Kiểm chéo may attach an annotated file: keep it.
                    for (TeamFile f : collected) {
                        boolean dup = false;
                        for (TeamFile old : wf.resultFiles) {
                            if (old.name.equals(f.name) && old.size == f.size) dup = true;
                        }
                        if (!dup) wf.resultFiles.add(f);
                    }
                }
            } else if (TeamEngine.STEP_LAM.equals(step)
                    || TeamEngine.STEP_CHOT.equals(step)) {
                addLog(wf, "Bước " + TeamEngine.stepLabel(step)
                        + " không thu được file tự tải nào (Muse có thể không gửi "
                        + "file, tự tải đang tắt, hoặc file chưa tải xong). "
                        + "Tiếp tục bằng nội dung chữ đã thu.");
            }
        }
        // Verdict handling for Kiểm chéo (+ its capture retry).
        int verdict = TeamEngine.VERDICT_UNKNOWN;
        if (TeamEngine.STEP_KIEM.equals(step)
                || TeamEngine.STEP_CAPTURE.equals(step)) {
            String token = TeamEngine.STEP_CAPTURE.equals(step)
                    ? wf.captureToken
                    : TeamEngine.markerToken(stepKey);
            verdict = TeamEngine.parseVerdict(captured, token);
            wf.kiemSummary = TeamEngine.tail(captured, 4000);
            if (verdict == TeamEngine.VERDICT_UNKNOWN
                    && TeamEngine.STEP_KIEM.equals(step)
                    && wf.captureAttempts < 1) {
                wf.captureAttempts++;
                wf.captureToken = token;
                addLog(wf, "Chưa đọc được kết luận Kiểm chéo vòng " + round
                        + ", sẽ mở lại chat kiểm chéo để đọc lại sau "
                        + Math.max(1, wf.delayMinutes) + " phút (không gửi prompt mới).");
                upsert(ctx, wf);
                dispatchStep(ctx, wf, TeamEngine.STEP_CAPTURE, round,
                        Math.max(1, wf.delayMinutes));
                return;
            }
            if (verdict != TeamEngine.VERDICT_UNKNOWN) {
                wf.lastVerdict = TeamEngine.verdictLabel(verdict);
                String line = "Vòng " + round + ": " + wf.lastVerdict;
                wf.verdictSummary = wf.verdictSummary.isEmpty()
                        ? line : wf.verdictSummary + "\n" + line;
                if (verdict == TeamEngine.VERDICT_FAIL) {
                    wf.lastDefects = TeamEngine.extractDefects(captured, token);
                } else {
                    wf.lastDefects = "";
                }
                addLog(wf, "Kiểm chéo vòng " + round + ": " + wf.lastVerdict + ".");
            }
        }
        if (TeamEngine.STEP_LAM.equals(step)) {
            wf.lamSummary = TeamEngine.tail(captured, 4000);
            if (!TeamEngine.hasCompletionMarker(captured,
                    TeamEngine.markerToken(stepKey))) {
                addLog(wf, "Bước Làm chưa thấy dòng HOÀN THÀNH trong nội dung thu về "
                        + "(best-effort), vẫn chuyển Kiểm chéo để chấm theo checklist.");
            }
        }
        if (TeamEngine.STEP_CHOT.equals(step)) {
            wf.chotSummary = TeamEngine.tail(captured, 4000);
        }

        boolean hasDest = wf.reportDest != null && wf.reportDest.slot > 0;
        TeamEngine.Transition t = TeamEngine.afterStep(step, round, wf.maxRounds,
                verdict, wf.approvalGate, hasDest);
        if (!t.reason.isEmpty()) addLog(wf, t.reason + ".");

        if (TeamEngine.ST_ERROR.equals(t.status)) {
            failRun(ctx, wf, t.reason);
            return;
        }
        if (TeamEngine.ST_WAIT_APPROVAL.equals(t.status)) {
            wf.pendingReport = buildReport(wf);
            wf.status = TeamEngine.ST_WAIT_APPROVAL;
            wf.currentStep = TeamEngine.STEP_REPORT;
            upsert(ctx, wf);
            Notify.showTeam(ctx, wf.id,
                    "Đội Muse chờ bạn duyệt · " + wf.name,
                    "Chốt final xong (" + wf.verdictSummary.replace('\n', ' ')
                            + "). Mở Đội Muse để xem báo cáo và duyệt gửi.");
            return;
        }
        if (TeamEngine.ST_DONE.equals(t.status)) {
            if (wf.lastReport.isEmpty() || TeamEngine.STEP_CHOT.equals(step)) {
                wf.lastReport = buildReport(wf);
            }
            finishRun(ctx, wf, "Hoàn tất", t.reason);
            return;
        }
        // Next step after pacing delay.
        upsert(ctx, wf);
        dispatchStep(ctx, wf, t.nextStep, t.nextRound, wf.delayMinutes);
    }

    private static String buildReport(Workflow wf) {
        List<String> names = new ArrayList<>();
        List<TeamFile> files = wf.finalFiles.isEmpty() ? wf.resultFiles : wf.finalFiles;
        for (TeamFile f : files) names.add(f.name);
        return TeamEngine.reportText(wf.name, wf.task, wf.currentRound, wf.maxRounds,
                wf.verdictSummary, names, wf.chotSummary,
                "CHƯA ĐẠT".equals(wf.lastVerdict) ? wf.lastDefects : "");
    }

    private static void finishRun(Context ctx, Workflow wf, String outcome,
                                  String summary) {
        wf.status = TeamEngine.ST_DONE;
        wf.pendingStepKey = "";
        wf.executingStepKey = "";
        wf.errorReason = "";
        addLog(wf, outcome + ": " + summary);
        addHistory(wf, outcome, summary + " · " + wf.verdictSummary);
        upsert(ctx, wf);
        Notify.showTeam(ctx, wf.id, "Đội Muse hoàn tất · " + wf.name,
                summary + ". Mở Đội Muse để xem báo cáo final.");
    }

    /** Stop with a clear reason + notification. Never silent. */
    static synchronized void failRun(Context ctx, Workflow wf, String reason) {
        wf.status = TeamEngine.ST_ERROR;
        wf.errorReason = reason;
        wf.pendingStepKey = "";
        wf.executingStepKey = "";
        addLog(wf, "LỖI: " + reason);
        addHistory(wf, "Lỗi", reason);
        upsert(ctx, wf);
        Notify.showTeam(ctx, wf.id, "Đội Muse bị lỗi · " + wf.name, reason);
        int slot = wf.roleForStep(wf.currentStep).slot;
        if (slot > 0) AutoLog.add(ctx, slot, "team", wf.name + ": " + reason);
    }

    /** Watchdog: dispatched step never reported back -> error, no re-send. */
    public static synchronized void watchdogCheck(Context ctx, long id, String stepKey) {
        Workflow wf = find(ctx, id);
        if (wf == null) return;
        if (!stepKey.equals(wf.executingStepKey)) return;
        if (wf.completedKeys.contains(stepKey)) return;
        if (System.currentTimeMillis() - wf.stepStartedAt < WATCHDOG_MS - 60_000) return;
        failRun(ctx, wf, "Bước " + TeamEngine.stepLabel(wf.currentStep)
                + " vòng " + wf.currentRound + " đã gửi nhưng quá "
                + (WATCHDOG_MS / 60000) + " phút không nhận được kết quả "
                + "(app/máy có thể đã bị dừng). Không tự gửi lại để tránh trùng "
                + "tin nhắn: Bạn mở chat kiểm tra rồi chạy lại quy trình.");
    }

    // ---------- approval gate / pause / resume ----------

    public static synchronized String approveFinal(Context ctx, long id) {
        Workflow wf = find(ctx, id);
        if (wf == null) return "Không tìm thấy quy trình.";
        if (!TeamEngine.ST_WAIT_APPROVAL.equals(wf.status)) {
            return "Quy trình không ở trạng thái chờ duyệt.";
        }
        wf.lastReport = wf.pendingReport;
        wf.pendingReport = "";
        addLog(wf, "Bạn đã duyệt báo cáo final.");
        if (wf.reportDest != null && wf.reportDest.slot > 0) {
            wf.status = TeamEngine.ST_RUNNING;
            wf.paused = false;
            upsert(ctx, wf);
            dispatchStep(ctx, wf, TeamEngine.STEP_REPORT, wf.currentRound, 0);
        } else {
            finishRun(ctx, wf, "Hoàn tất",
                    "Bạn đã duyệt, báo cáo lưu trong app (không gửi ra ngoài)");
        }
        return null;
    }

    public static synchronized String rejectFinal(Context ctx, long id) {
        Workflow wf = find(ctx, id);
        if (wf == null) return "Không tìm thấy quy trình.";
        if (!TeamEngine.ST_WAIT_APPROVAL.equals(wf.status)) {
            return "Quy trình không ở trạng thái chờ duyệt.";
        }
        wf.lastReport = wf.pendingReport;
        wf.pendingReport = "";
        addLog(wf, "Bạn không duyệt gửi ra ngoài, báo cáo chỉ lưu trong app.");
        finishRun(ctx, wf, "Hoàn tất", "Bạn không gửi báo cáo ra ngoài");
        return null;
    }

    public static synchronized void pause(Context ctx, long id) {
        Workflow wf = find(ctx, id);
        if (wf == null) return;
        wf.paused = true;
        if (TeamEngine.ST_RUNNING.equals(wf.status)
                && wf.executingStepKey.isEmpty()) {
            wf.status = TeamEngine.ST_PAUSED;
            Scheduler.cancelTeamStepAlarm(ctx, wf);
        }
        addLog(wf, "Bạn tạm dừng quy trình"
                + (wf.executingStepKey.isEmpty() ? "."
                        : " (bước đang chạy sẽ xong rồi dừng trước bước kế)."));
        upsert(ctx, wf);
    }

    public static synchronized void resume(Context ctx, long id) {
        Workflow wf = find(ctx, id);
        if (wf == null) return;
        wf.paused = false;
        addLog(wf, "Bạn tiếp tục quy trình.");
        if (!wf.pendingStepKey.isEmpty() && wf.executingStepKey.isEmpty()
                && (TeamEngine.ST_PAUSED.equals(wf.status)
                        || TeamEngine.ST_RUNNING.equals(wf.status))) {
            wf.status = TeamEngine.ST_RUNNING;
            String key = wf.pendingStepKey;
            upsert(ctx, wf);
            if (wf.pendingAt > System.currentTimeMillis()) {
                Scheduler.scheduleTeamStepAlarm(ctx, wf, wf.pendingAt);
            } else {
                executePendingStep(ctx, wf.id, key);
            }
        } else {
            if (TeamEngine.ST_PAUSED.equals(wf.status)) {
                wf.status = TeamEngine.ST_IDLE;
            }
            upsert(ctx, wf);
        }
    }

    // ---------- wakeup ----------

    /** Wakeup alarm fired (or missed-run catch-up). Advances the schedule. */
    public static synchronized void onWakeup(Context ctx, long id,
                                             long scheduledTime, boolean late) {
        Workflow wf = find(ctx, id);
        if (wf == null || !wf.wakeupEnabled) return;
        String key = TeamEngine.wakeupKey(id, scheduledTime);
        if (key.equals(wf.lastWakeupKey)) return; // already handled
        wf.lastWakeupKey = key;
        advanceWakeup(ctx, wf);
        if (wf.paused) {
            addLog(wf, "Tới giờ đánh thức " + when(scheduledTime)
                    + " nhưng quy trình đang tạm dừng, không chạy.");
            upsert(ctx, wf);
            Notify.showTeam(ctx, wf.id, "Đội Muse đang tạm dừng · " + wf.name,
                    "Tới giờ đánh thức nhưng quy trình đang tạm dừng nên không chạy.");
            return;
        }
        if (wf.isRunning()) {
            addLog(wf, "Tới giờ đánh thức " + when(scheduledTime)
                    + " nhưng quy trình đang chạy, bỏ qua lượt này.");
            upsert(ctx, wf);
            return;
        }
        upsert(ctx, wf);
        startRun(ctx, id, late ? "chạy bù giờ đánh thức " + when(scheduledTime)
                : "giờ đánh thức " + when(scheduledTime));
    }

    private static void advanceWakeup(Context ctx, Workflow wf) {
        if (wf.repeat == TeamEngine.REPEAT_ONCE) {
            wf.wakeupEnabled = false;
            wf.nextWakeup = 0;
        } else {
            wf.nextWakeup = TeamEngine.nextWakeup(wf.repeat, wf.hour, wf.minute,
                    wf.dateMillis, System.currentTimeMillis());
        }
        Scheduler.scheduleTeamWakeup(ctx, wf);
    }

    /** Missed wakeups: within 2h grace run late, after that report missed. */
    public static synchronized void checkMissed(Context ctx) {
        long now = System.currentTimeMillis();
        for (Workflow wf : loadAll(ctx)) {
            if (!wf.wakeupEnabled || wf.nextWakeup <= 0) continue;
            if (wf.nextWakeup > now - 90_000) continue; // future / firing now
            String key = TeamEngine.wakeupKey(wf.id, wf.nextWakeup);
            if (key.equals(wf.lastWakeupKey)) continue;
            if (now - wf.nextWakeup <= GRACE_MS) {
                onWakeup(ctx, wf.id, wf.nextWakeup, true);
            } else {
                long missedAt = wf.nextWakeup;
                wf.lastWakeupKey = key;
                advanceWakeup(ctx, wf);
                addLog(wf, "Bỏ lỡ giờ đánh thức " + when(missedAt)
                        + " (quá 2 giờ, máy tắt/app bị dừng quá lâu), không chạy bù.");
                addHistory(wf, "Bỏ lỡ", "Bỏ lỡ giờ đánh thức " + when(missedAt));
                upsert(ctx, wf);
                Notify.showTeam(ctx, wf.id, "Đội Muse bỏ lỡ giờ chạy · " + wf.name,
                        "Giờ đánh thức " + when(missedAt)
                                + " không chạy vì máy tắt/app bị dừng quá lâu.");
            }
        }
    }

    /** Boot / app open: re-arm wakeup + pending-step alarms, watchdog stale. */
    public static synchronized void rescheduleAll(Context ctx) {
        long now = System.currentTimeMillis();
        for (Workflow wf : loadAll(ctx)) {
            if (wf.wakeupEnabled && wf.nextWakeup > now) {
                Scheduler.scheduleTeamWakeup(ctx, wf);
            }
            if (!wf.pendingStepKey.isEmpty() && wf.executingStepKey.isEmpty()
                    && !wf.paused && TeamEngine.ST_RUNNING.equals(wf.status)) {
                if (wf.pendingAt > now) {
                    Scheduler.scheduleTeamStepAlarm(ctx, wf, wf.pendingAt);
                } else {
                    executePendingStep(ctx, wf.id, wf.pendingStepKey);
                }
            } else if (!wf.executingStepKey.isEmpty()
                    && now - wf.stepStartedAt > WATCHDOG_MS) {
                watchdogCheck(ctx, wf.id, wf.executingStepKey);
            } else if (!wf.executingStepKey.isEmpty()) {
                Scheduler.scheduleTeamWatchdog(ctx, wf,
                        wf.stepStartedAt + WATCHDOG_MS);
            }
        }
    }

    // ---------- step spec for AccountService ----------

    /** Everything the account service needs to execute one step. */
    public static final class StepSpec {
        public int slot;
        public String step = "";
        public int round;
        public String prompt = "";
        public String targetUrl = "";
        public String token = "";
        public boolean captureOnly;
        public long waitMillis;
        public final List<Jobs.Attachment> attachments = new ArrayList<>();
    }

    /**
     * Build the spec for the workflow's current step, mirroring attachment
     * files under files/jobs/ for AttachProvider. Null when the step key is
     * stale (already completed / superseded) so the service does nothing.
     */
    public static synchronized StepSpec stepSpec(Context ctx, long id, String stepKey) {
        Workflow wf = find(ctx, id);
        if (wf == null || !stepKey.equals(wf.currentStepKey)) return null;
        if (wf.completedKeys.contains(stepKey)) return null;
        StepSpec spec = new StepSpec();
        spec.step = wf.currentStep;
        spec.round = wf.currentRound;
        Role role = wf.roleForStep(spec.step);
        spec.slot = role.slot;
        spec.targetUrl = Store.homeUrlForSlot(ctx, role.slot);
        spec.token = TeamEngine.STEP_CAPTURE.equals(spec.step)
                ? wf.captureToken : TeamEngine.markerToken(stepKey);
        spec.captureOnly = TeamEngine.STEP_CAPTURE.equals(spec.step);

        List<TeamFile> attach = new ArrayList<>();
        if (TeamEngine.STEP_LAM.equals(spec.step)) {
            attach.addAll(wf.inputFiles);
            if (spec.round > 1) attach.addAll(wf.resultFiles);
        } else if (TeamEngine.STEP_KIEM.equals(spec.step)
                || TeamEngine.STEP_CHOT.equals(spec.step)) {
            attach.addAll(wf.resultFiles);
        } else if (TeamEngine.STEP_REPORT.equals(spec.step)) {
            attach.addAll(wf.finalFiles.isEmpty() ? wf.resultFiles : wf.finalFiles);
        }
        List<String> attachedNames = mirrorAttachments(ctx, wf, stepKey, attach, spec);

        switch (spec.step) {
            case TeamEngine.STEP_LAM:
                spec.prompt = TeamEngine.lamPrompt(wf.name, wf.task, wf.checklist,
                        attachedNames, spec.round, wf.maxRounds,
                        spec.round > 1 ? wf.lastDefects : "", spec.token);
                spec.waitMillis = 12 * 60_000L;
                break;
            case TeamEngine.STEP_KIEM:
                spec.prompt = TeamEngine.kiemPrompt(wf.name, wf.task, wf.checklist,
                        attachedNames, spec.round, wf.maxRounds, spec.token)
                        + "\nTÓM TẮT CỦA CLAUDE LÀM (nội dung chữ thu về, best-effort):\n"
                        + TeamEngine.tail(wf.lamSummary, 2500);
                spec.waitMillis = 12 * 60_000L;
                break;
            case TeamEngine.STEP_CHOT:
                spec.prompt = TeamEngine.chotPrompt(wf.name, wf.task, wf.checklist,
                        attachedNames, wf.verdictSummary,
                        "CHƯA ĐẠT".equals(wf.lastVerdict) ? wf.lastDefects : "",
                        spec.token)
                        + "\nKẾT LUẬN KIỂM CHÉO GẦN NHẤT (best-effort):\n"
                        + TeamEngine.tail(wf.kiemSummary, 2500);
                spec.waitMillis = 12 * 60_000L;
                break;
            case TeamEngine.STEP_REPORT:
                spec.prompt = wf.lastReport.isEmpty() ? buildReport(wf) : wf.lastReport;
                spec.waitMillis = 90_000L;
                break;
            default: // capture: no prompt, just read the page
                spec.prompt = "";
                spec.waitMillis = 60_000L;
                break;
        }
        if (!spec.prompt.isEmpty()
                && !TeamEngine.STEP_REPORT.equals(spec.step)) {
            spec.prompt += LibraryStore.contextPack(ctx);
        }
        return spec;
    }

    private static File mirrorDir(Context ctx, Workflow wf, String stepKey) {
        String safe = stepKey.replaceAll("[^A-Za-z0-9_-]", "_");
        return new File(ctx.getFilesDir(), "jobs/team-" + wf.id + "-" + safe);
    }

    /**
     * Mirror canonical team files into files/jobs/team-.../ so
     * AttachProvider can serve them to the upload chooser. Returns the
     * names actually mirrored (prompt must only promise those).
     */
    private static List<String> mirrorAttachments(Context ctx, Workflow wf,
                                                  String stepKey,
                                                  List<TeamFile> files,
                                                  StepSpec spec) {
        List<String> names = new ArrayList<>();
        if (files.isEmpty()) return names;
        File dir = mirrorDir(ctx, wf, stepKey);
        Backup.deleteRecursively(dir);
        if (!dir.mkdirs() && !dir.isDirectory()) {
            addLog(wf, "Không tạo được thư mục đính kèm tạm cho bước "
                    + TeamEngine.stepLabel(wf.currentStep) + ".");
            upsert(ctx, wf);
            return names;
        }
        for (TeamFile f : files) {
            File from = f.file(ctx);
            if (!from.isFile()) {
                addLog(wf, "File đính kèm bị thiếu, không gửi được: " + f.name);
                continue;
            }
            File dest = uniqueFile(dir, f.name);
            try (InputStream in = new FileInputStream(from);
                 FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            } catch (Exception e) {
                addLog(wf, "Không sao chép được file đính kèm: " + f.name);
                continue;
            }
            Jobs.Attachment at = new Jobs.Attachment();
            at.name = dest.getName();
            at.stored = "jobs/" + dir.getName() + "/" + dest.getName();
            at.size = dest.length();
            String ext = dest.getName().contains(".")
                    ? dest.getName().substring(dest.getName().lastIndexOf('.') + 1)
                            .toLowerCase(Locale.ROOT) : "";
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            at.mime = mime != null ? mime : "";
            spec.attachments.add(at);
            names.add(dest.getName());
        }
        upsert(ctx, wf); // persist any mirror warnings
        return names;
    }

    private static void cleanupMirror(Context ctx, Workflow wf, String stepKey) {
        Backup.deleteRecursively(mirrorDir(ctx, wf, stepKey));
    }

    // ---------- collect auto-downloaded files ----------

    /**
     * Copy files auto-downloaded for {@code slot} since {@code sinceMillis}
     * from Downloads/MuseLEHA/<account>/ into the workflow out dir.
     * Best-effort: any file that account downloaded in the window is
     * collected and named in the log for Bạn to verify.
     */
    static List<TeamFile> collectDownloads(Context ctx, Workflow wf, int slot,
                                           long sinceMillis, String step, int round) {
        List<TeamFile> out = new ArrayList<>();
        Store.Account account = Store.loadAccount(ctx, slot);
        String folder = Downloader.sanitize(account.displayName(), "Muse " + slot);
        File destDir = new File(workflowDir(ctx, wf.id),
                "out/" + wf.runId + "/" + step + "-r" + round);
        if (!destDir.mkdirs() && !destDir.isDirectory()) return out;
        String relPrefix = "team/" + wf.id + "/out/" + wf.runId
                + "/" + step + "-r" + round + "/";
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                String rel = Environment.DIRECTORY_DOWNLOADS
                        + "/MuseLEHA/" + folder + "/";
                long sinceSec = Math.max(0, sinceMillis / 1000 - 5);
                try (Cursor c = ctx.getContentResolver().query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.Downloads._ID,
                                MediaStore.Downloads.DISPLAY_NAME},
                        MediaStore.Downloads.RELATIVE_PATH + "=? AND "
                                + MediaStore.Downloads.DATE_ADDED + ">=?",
                        new String[]{rel, String.valueOf(sinceSec)},
                        MediaStore.Downloads.DATE_ADDED + " DESC")) {
                    if (c != null) {
                        while (c.moveToNext() && out.size() < 10) {
                            long mediaId = c.getLong(0);
                            String name = c.getString(1);
                            if (name == null || name.trim().isEmpty()) continue;
                            name = name.replaceAll("[\\/:*?\"<>|]", "_");
                            Uri uri = android.content.ContentUris.withAppendedId(
                                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, mediaId);
                            File dest = uniqueFile(destDir, name);
                            long copied = copyUri(ctx, uri, dest);
                            if (copied > 0) {
                                TeamFile f = new TeamFile();
                                f.name = dest.getName();
                                f.stored = relPrefix + dest.getName();
                                f.size = copied;
                                out.add(f);
                            } else {
                                dest.delete();
                            }
                        }
                    }
                }
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS), "MuseLEHA/" + folder);
                File[] files = dir.listFiles();
                if (files != null) {
                    java.util.Arrays.sort(files, (a, b) ->
                            Long.compare(b.lastModified(), a.lastModified()));
                    for (File src : files) {
                        if (out.size() >= 10) break;
                        if (!src.isFile() || src.lastModified() < sinceMillis - 5000) {
                            continue;
                        }
                        File dest = uniqueFile(destDir, src.getName());
                        long copied;
                        try (InputStream in = new FileInputStream(src);
                             FileOutputStream o = new FileOutputStream(dest)) {
                            copied = copyStream(in, o);
                        }
                        if (copied > 0) {
                            TeamFile f = new TeamFile();
                            f.name = dest.getName();
                            f.stored = relPrefix + dest.getName();
                            f.size = copied;
                            out.add(f);
                        } else {
                            dest.delete();
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Best-effort collection; caller logs "no files" when empty.
        }
        return out;
    }

    private static long copyUri(Context ctx, Uri uri, File dest) {
        try (InputStream in = ctx.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(dest)) {
            if (in == null) return 0;
            return copyStream(in, out);
        } catch (Exception e) {
            return 0;
        }
    }

    private static long copyStream(InputStream in, FileOutputStream out)
            throws Exception {
        byte[] buf = new byte[64 * 1024];
        long total = 0;
        int r;
        while ((r = in.read(buf)) > 0) {
            out.write(buf, 0, r);
            total += r;
        }
        return total;
    }
}
