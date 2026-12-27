package com.leha.museleha;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Calendar;
import java.util.List;

/**
 * Scheduled jobs ("lịch gửi việc") per account, stored in filesDir/jobs.json.
 * Main process writes; alarm receiver / account services read and update
 * run-state. Each occurrence id is jobId@scheduledTime so alarm + boot +
 * retry can never double-send the same occurrence.
 */
public final class Jobs {
    public static final int REPEAT_ONCE = 0;
    public static final int REPEAT_DAILY = 1;
    public static final int REPEAT_WEEKLY = 2;

    public static final int TARGET_NEW = 0;
    public static final int TARGET_URL = 1;
    public static final int TARGET_CURRENT = 2;

    private Jobs() {}

    /** One file/image attached to a job, copied into app storage. */
    public static final class Attachment {
        public String name = "";
        public String stored = ""; // relative: jobs/<jobId>/<file>
        public long size;
        public String mime = "";

        public File file(Context ctx) {
            return new File(ctx.getFilesDir(), stored);
        }

        public boolean isImage() {
            return mime != null && mime.startsWith("image/");
        }
    }

    public static final class Job {
        public long id;
        public int slot;
        public String prompt = "";
        public int hour = 8;
        public int minute = 0;
        public int repeat = REPEAT_DAILY;
        public int daysMask = 0x7F; // bit0=Mon .. bit6=Sun
        public boolean enabled = true;
        public int targetType = TARGET_NEW;
        public String targetUrl = "";
        public long createdAt;
        public long nextRun;      // millis of next scheduled occurrence
        public String lastRunKey = ""; // occurrence id already handled
        public long dateMillis;   // exact date for REPEAT_ONCE (0 = legacy)
        public String lastError = "";   // last send failure reason (1.9.17)
        public long lastResultAt;       // last send attempt result time
        public int retryCount;          // consecutive failures
        public final List<Attachment> attachments = new ArrayList<>();

        public String occurrenceKey(long scheduledTime) {
            return id + "@" + scheduledTime;
        }

        public String repeatLabel() {
            if (repeat == REPEAT_ONCE) return "Đúng ngày giờ";
            if (repeat == REPEAT_DAILY) return "Hằng ngày";
            String[] names = {"T2", "T3", "T4", "T5", "T6", "T7", "CN"};
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 7; i++) {
                if ((daysMask & (1 << i)) != 0) {
                    if (sb.length() > 0) sb.append(" ");
                    sb.append(names[i]);
                }
            }
            return sb.length() == 0 ? "Ngày trong tuần" : sb.toString();
        }

        public String timeLabel() {
            return String.format("%02d:%02d", hour, minute);
        }
    }

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), "jobs.json");
    }

    public static synchronized List<Job> loadAll(Context ctx) {
        List<Job> out = new ArrayList<>();
        JSONObject root = Store.readJson(file(ctx));
        JSONArray arr = root != null ? root.optJSONArray("jobs") : null;
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Job j = new Job();
            j.id = o.optLong("id");
            j.slot = o.optInt("slot");
            j.prompt = o.optString("prompt", "");
            j.hour = o.optInt("hour", 8);
            j.minute = o.optInt("minute", 0);
            j.repeat = o.optInt("repeat", REPEAT_DAILY);
            j.daysMask = o.optInt("daysMask", 0x7F);
            j.enabled = o.optBoolean("enabled", true);
            j.targetType = o.optInt("targetType", TARGET_NEW);
            j.targetUrl = o.optString("targetUrl", "");
            j.createdAt = o.optLong("createdAt", 0);
            j.nextRun = o.optLong("nextRun", 0);
            j.lastRunKey = o.optString("lastRunKey", "");
            j.dateMillis = o.optLong("dateMillis", 0);
            j.lastError = o.optString("lastError", "");
            j.lastResultAt = o.optLong("lastResultAt", 0);
            j.retryCount = o.optInt("retryCount", 0);
            JSONArray atts = o.optJSONArray("attachments");
            if (atts != null) {
                for (int k = 0; k < atts.length(); k++) {
                    JSONObject ao = atts.optJSONObject(k);
                    if (ao == null) continue;
                    Attachment at = new Attachment();
                    at.name = ao.optString("name", "");
                    at.stored = ao.optString("stored", "");
                    at.size = ao.optLong("size", 0);
                    at.mime = ao.optString("mime", "");
                    if (!at.stored.isEmpty()) j.attachments.add(at);
                }
            }
            if (j.id != 0 && j.slot >= 1 && j.slot <= Store.SLOTS) out.add(j);
        }
        return out;
    }

    public static synchronized void saveAll(Context ctx, List<Job> jobs) {
        try {
            JSONArray arr = new JSONArray();
            for (Job j : jobs) {
                JSONObject o = new JSONObject();
                o.put("id", j.id);
                o.put("slot", j.slot);
                o.put("prompt", j.prompt);
                o.put("hour", j.hour);
                o.put("minute", j.minute);
                o.put("repeat", j.repeat);
                o.put("daysMask", j.daysMask);
                o.put("enabled", j.enabled);
                o.put("targetType", j.targetType);
                o.put("targetUrl", j.targetUrl);
                o.put("createdAt", j.createdAt);
                o.put("nextRun", j.nextRun);
                o.put("lastRunKey", j.lastRunKey);
                o.put("dateMillis", j.dateMillis);
                o.put("lastError", j.lastError);
                o.put("lastResultAt", j.lastResultAt);
                o.put("retryCount", j.retryCount);
                JSONArray atts = new JSONArray();
                for (Attachment at : j.attachments) {
                    JSONObject ao = new JSONObject();
                    ao.put("name", at.name);
                    ao.put("stored", at.stored);
                    ao.put("size", at.size);
                    ao.put("mime", at.mime);
                    atts.put(ao);
                }
                o.put("attachments", atts);
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("jobs", arr);
            Store.writeJson(file(ctx), root);
        } catch (Exception ignored) {
        }
    }

    /** Jobs of a slot, soonest next run first (disabled last). */
    public static List<Job> forSlot(Context ctx, int slot) {
        List<Job> out = new ArrayList<>();
        for (Job j : loadAll(ctx)) if (j.slot == slot) out.add(j);
        out.sort(Comparator
                .comparingInt((Job j) -> (j.enabled && j.nextRun > 0) ? 0 : 1)
                .thenComparingLong(j -> j.nextRun > 0 ? j.nextRun : Long.MAX_VALUE)
                .thenComparingLong(j -> j.createdAt));
        return out;
    }

    public static Job find(Context ctx, long id) {
        for (Job j : loadAll(ctx)) if (j.id == id) return j;
        return null;
    }

    public static synchronized void upsert(Context ctx, Job job) {
        List<Job> all = loadAll(ctx);
        boolean replaced = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id == job.id) {
                all.set(i, job);
                replaced = true;
                break;
            }
        }
        if (!replaced) all.add(job);
        saveAll(ctx, all);
    }

    public static synchronized void delete(Context ctx, long id) {
        List<Job> all = loadAll(ctx);
        all.removeIf(j -> j.id == id);
        saveAll(ctx, all);
        Backup.deleteRecursively(attachmentDir(ctx, id));
    }

    public static synchronized void deleteForSlot(Context ctx, int slot) {
        List<Job> all = loadAll(ctx);
        for (Job j : all) {
            if (j.slot == slot) Backup.deleteRecursively(attachmentDir(ctx, j.id));
        }
        all.removeIf(j -> j.slot == slot);
        saveAll(ctx, all);
    }

    // ---------- attachments ----------

    public static File attachmentDir(Context ctx, long jobId) {
        return new File(ctx.getFilesDir(), "jobs/" + jobId);
    }

    /**
     * Copy a picked file/image into files/jobs/<jobId>/ so the schedule
     * keeps working even if the original is deleted. Null on failure.
     */
    public static Attachment copyAttachment(Context ctx, long jobId, Uri uri) {
        try {
            String name = null;
            long size = -1;
            try (Cursor c = ctx.getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                    null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    int si = c.getColumnIndex(OpenableColumns.SIZE);
                    if (ni >= 0) name = c.getString(ni);
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si);
                }
            }
            if (name == null || name.trim().isEmpty()) name = "file-" + System.currentTimeMillis();
            name = name.replaceAll("[\\/:*?\"<>|]", "_");
            String mime = ctx.getContentResolver().getType(uri);
            File dir = attachmentDir(ctx, jobId);
            if (!dir.mkdirs() && !dir.isDirectory()) return null;
            File dest = new File(dir, name);
            int n = 1;
            while (dest.exists()) {
                int dot = name.lastIndexOf('.');
                String base = dot > 0 ? name.substring(0, dot) : name;
                String ext = dot > 0 ? name.substring(dot) : "";
                dest = new File(dir, base + " (" + (++n) + ")" + ext);
            }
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
            Attachment at = new Attachment();
            at.name = dest.getName();
            at.stored = "jobs/" + jobId + "/" + dest.getName();
            at.size = copied > 0 ? copied : Math.max(size, 0);
            at.mime = mime != null ? mime : "";
            return at;
        } catch (Exception e) {
            return null;
        }
    }

    /** Duplicate a job (new id, own copy of attachment files). */
    public static Job duplicate(Context ctx, Job src) {
        Job copy = new Job();
        copy.id = System.currentTimeMillis();
        copy.slot = src.slot;
        copy.prompt = src.prompt;
        copy.hour = src.hour;
        copy.minute = src.minute;
        copy.repeat = src.repeat;
        copy.daysMask = src.daysMask;
        copy.enabled = src.enabled;
        copy.targetType = src.targetType;
        copy.targetUrl = src.targetUrl;
        copy.createdAt = System.currentTimeMillis();
        copy.dateMillis = src.dateMillis;
        for (Attachment at : src.attachments) {
            File from = at.file(ctx);
            if (!from.isFile()) continue;
            File dir = attachmentDir(ctx, copy.id);
            dir.mkdirs();
            File dest = new File(dir, at.name);
            try (InputStream in = new java.io.FileInputStream(from);
                 FileOutputStream out = new FileOutputStream(dest)) {
                Backup.copy(in, out);
                Attachment na = new Attachment();
                na.name = at.name;
                na.stored = "jobs/" + copy.id + "/" + at.name;
                na.size = dest.length();
                na.mime = at.mime;
                copy.attachments.add(na);
            } catch (Exception ignored) {
            }
        }
        copy.nextRun = computeNextRun(copy, System.currentTimeMillis());
        if (copy.nextRun <= 0) copy.enabled = false;
        upsert(ctx, copy);
        return copy;
    }

    /**
     * Clone all schedule templates of one account to another (new ids, own
     * attachment copies, recomputed next runs). Login/session never copied.
     * Returns how many jobs were cloned.
     */
    public static int cloneForSlot(Context ctx, int srcSlot, int dstSlot) {
        int count = 0;
        for (Job src : forSlot(ctx, srcSlot)) {
            Job copy = duplicate(ctx, src);
            copy.slot = dstSlot;
            copy.lastRunKey = "";
            copy.nextRun = computeNextRun(copy, System.currentTimeMillis());
            if (copy.nextRun <= 0) copy.enabled = false;
            upsert(ctx, copy);
            Scheduler.schedule(ctx, copy);
            count++;
        }
        return count;
    }

    /**
     * Next occurrence strictly after {@code afterMillis}. For REPEAT_ONCE the
     * next HH:mm (today if still ahead, else tomorrow). Returns 0 if none.
     */
    public static long computeNextRun(Job job, long afterMillis) {
        if (job.repeat == REPEAT_ONCE && job.dateMillis > 0) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(job.dateMillis);
            c.set(Calendar.HOUR_OF_DAY, job.hour);
            c.set(Calendar.MINUTE, job.minute);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            return c.getTimeInMillis() > afterMillis ? c.getTimeInMillis() : 0;
        }
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(afterMillis);
        for (int addDays = 0; addDays < 8; addDays++) {
            Calendar c = (Calendar) cal.clone();
            c.add(Calendar.DAY_OF_YEAR, addDays);
            c.set(Calendar.HOUR_OF_DAY, job.hour);
            c.set(Calendar.MINUTE, job.minute);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            if (c.getTimeInMillis() <= afterMillis) continue;
            if (job.repeat == REPEAT_WEEKLY) {
                int dow = c.get(Calendar.DAY_OF_WEEK); // Sun=1..Sat=7
                int idx = (dow + 5) % 7; // Mon=0..Sun=6
                if ((job.daysMask & (1 << idx)) == 0) continue;
            }
            return c.getTimeInMillis();
        }
        return 0;
    }
}
