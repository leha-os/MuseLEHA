package com.leha.museleha;

import android.app.ActivityManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Scheduled automatic backup to a user-chosen folder (SAF tree, persisted
 * permission). Runs daily 02:00 or weekly Sunday 02:00, keeps the last N
 * files, logs + notifies the result. The file is the same zip format as a
 * manual backup, ALWAYS encrypted (AES-256-GCM + PBKDF2, Crypto)
 * with a passphrase the user sets once; only its AndroidKeyStore-
 * encrypted form is stored on-device, never plaintext, and it is
 * stripped from backups. No passphrase set = no auto backup runs
 * (never an unencrypted session file). Account processes are
 * closed first for a
 * consistent copy, exactly like a manual backup; keep-alive restarts after.
 */
public final class AutoBackup {
    private AutoBackup() {}

    public static final String PREFIX = "MuseLEHA-auto-";

    public static boolean enabled(Context ctx) {
        return Store.settingBool(ctx, "autoBackupEnabled", false)
                && !treeUri(ctx).isEmpty()
                && hasPassphrase(ctx);
    }

    /** Passphrase stored only KeyStore-encrypted (SandboxSecrets). */
    public static boolean hasPassphrase(Context ctx) {
        return !passphrase(ctx).isEmpty();
    }

    static String passphrase(Context ctx) {
        return SandboxSecrets.decrypt(
                Store.settingString(ctx, "autoBackupPassEnc", ""));
    }

    /** Set/change passphrase; false when KeyStore cannot store it
     *  (then nothing is saved — never plaintext). */
    public static boolean setPassphrase(Context ctx, String pass) {
        if (pass == null || pass.length() < 6) return false;
        String enc = SandboxSecrets.encrypt(pass);
        if (enc.isEmpty()) return false;
        Store.putSetting(ctx, "autoBackupPassEnc", enc);
        return true;
    }

    public static String treeUri(Context ctx) {
        return Store.settingString(ctx, "autoBackupTreeUri", "");
    }

    /** 0 = daily, 1 = weekly. */
    public static int frequency(Context ctx) {
        return Store.settingInt(ctx, "autoBackupFreq", 0);
    }

    public static int keepCount(Context ctx) {
        int v = Store.settingInt(ctx, "autoBackupKeep", 5);
        return (v == 3 || v == 5 || v == 10) ? v : 5;
    }

    public static long lastRun(Context ctx) {
        return Store.settingLong(ctx, "autoBackupLastAt", 0);
    }

    public static String lastResult(Context ctx) {
        return Store.settingString(ctx, "autoBackupLastResult", "");
    }

    /** Next 02:00 (daily) or next Sunday 02:00 (weekly), strictly future. */
    public static long nextRun(Context ctx, long afterMillis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(afterMillis);
        c.set(Calendar.HOUR_OF_DAY, 2);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (frequency(ctx) == 0) {
            if (c.getTimeInMillis() <= afterMillis) c.add(Calendar.DAY_OF_YEAR, 1);
        } else {
            while (c.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY
                    || c.getTimeInMillis() <= afterMillis) {
                c.add(Calendar.DAY_OF_YEAR, 1);
            }
        }
        return c.getTimeInMillis();
    }

    /** Human label for the chosen folder, best effort from the tree URI. */
    public static String folderLabel(Context ctx) {
        String uri = treeUri(ctx);
        if (uri.isEmpty()) return "Chưa chọn";
        try {
            String docId = DocumentsContract.getTreeDocumentId(Uri.parse(uri));
            int colon = docId.lastIndexOf(':');
            String path = colon >= 0 ? docId.substring(colon + 1) : docId;
            return path.isEmpty() ? docId : path;
        } catch (Exception e) {
            return "Đã chọn";
        }
    }

    /**
     * Run one automatic backup now (blocking; call off the UI thread).
     * Returns a short result message; also stored + notified.
     */
    public static String runNow(Context ctx) {
        String result;
        File tmpZip = new File(ctx.getCacheDir(), "autobackup-tmp.zip");
        File tmpEnc = new File(ctx.getCacheDir(), "autobackup-tmp.mleha");
        try {
            if (treeUri(ctx).isEmpty()) throw new Exception("Chưa chọn thư mục sao lưu");
            String pass = passphrase(ctx);
            if (pass.isEmpty()) {
                throw new Exception("Chưa đặt mật khẩu sao lưu tự "
                        + "động — không tạo tệp chứa phiên đăng "
                        + "nhập khi chưa mã hoá");
            }
            Store.sendCloseAll(ctx, true);
            Thread.sleep(1100);
            killBackground(ctx);
            Thread.sleep(300);
            Backup.writeBackupZip(ctx, tmpZip);
            char[] pw = pass.toCharArray();
            try (java.io.FileInputStream in =
                         new java.io.FileInputStream(tmpZip);
                 java.io.FileOutputStream out =
                         new java.io.FileOutputStream(tmpEnc)) {
                Crypto.encrypt(in, out, pw);
            } finally {
                java.util.Arrays.fill(pw, '\0');
            }
            tmpZip.delete();
            String name = PREFIX + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)
                    .format(new Date()) + ".mleha";
            writeToTree(ctx, name, tmpEnc);
            int deleted = pruneTree(ctx, keepCount(ctx));
            result = "Đã sao lưu mã hoá " + name + " (" + Backup.humanSize(tmpEnc.length()) + ")"
                    + (deleted > 0 ? ", xoá " + deleted + " bản cũ" : "");
            Store.putSetting(ctx, "autoBackupLastAt", System.currentTimeMillis());
            Store.putSetting(ctx, "autoBackupLastResult", result);
            restartKeepAlive(ctx);
            Notify.show(ctx, Notify.CH_JOB, 7001, Math.max(1, Store.lastSlot(ctx)),
                    "Sao lưu tự động xong", result);
        } catch (Exception e) {
            result = "Sao lưu tự động thất bại: "
                    + (e.getMessage() == null ? e.toString() : e.getMessage());
            Store.putSetting(ctx, "autoBackupLastAt", System.currentTimeMillis());
            Store.putSetting(ctx, "autoBackupLastResult", result);
            restartKeepAlive(ctx);
            Notify.show(ctx, Notify.CH_JOB, 7001, Math.max(1, Store.lastSlot(ctx)),
                    "Sao lưu tự động thất bại", result);
        } finally {
            tmpZip.delete();
            tmpEnc.delete();
        }
        Scheduler.scheduleAutoBackup(ctx);
        return result;
    }

    private static void killBackground(Context ctx) {
        try {
            ActivityManager am = (ActivityManager)
                    ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) am.killBackgroundProcesses(ctx.getPackageName());
        } catch (Exception ignored) {
        }
    }

    private static void restartKeepAlive(Context ctx) {
        for (Store.Account a : Store.loadAccounts(ctx)) {
            if (a.keepAlive && a.used()) Scheduler.startKeepAlive(ctx, a.slot);
        }
    }

    // ---------- SAF tree file operations (no androidx DocumentFile) ----------

    private static Uri childrenUri(Context ctx) {
        Uri tree = Uri.parse(treeUri(ctx));
        return DocumentsContract.buildChildDocumentsUriUsingTree(tree,
                DocumentsContract.getTreeDocumentId(tree));
    }

    private static Uri treeDocumentUri(Context ctx) {
        Uri tree = Uri.parse(treeUri(ctx));
        return DocumentsContract.buildDocumentUriUsingTree(tree,
                DocumentsContract.getTreeDocumentId(tree));
    }

    private static void writeToTree(Context ctx, String name, File src) throws Exception {
        Uri created = DocumentsContract.createDocument(ctx.getContentResolver(),
                treeDocumentUri(ctx), "application/octet-stream", name);
        if (created == null) throw new Exception("Không tạo được tệp trong thư mục đã chọn");
        try (FileInputStream in = new FileInputStream(src);
             OutputStream out = ctx.getContentResolver().openOutputStream(created, "w")) {
            if (out == null) throw new Exception("Không ghi được tệp sao lưu");
            Backup.copy(in, out);
        }
    }

    private static final class TreeFile {
        String docId;
        String name;
        long modified;
    }

    private static List<TreeFile> listAutoBackups(Context ctx) {
        List<TreeFile> out = new ArrayList<>();
        String[] cols = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
        };
        try (Cursor c = ctx.getContentResolver().query(childrenUri(ctx), cols,
                null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext()) {
                String name = c.getString(1);
                if (name == null || !name.startsWith(PREFIX)
                        || !name.endsWith(".mleha")) continue;
                TreeFile f = new TreeFile();
                f.docId = c.getString(0);
                f.name = name;
                f.modified = c.isNull(2) ? 0 : c.getLong(2);
                out.add(f);
            }
        } catch (Exception ignored) {
        }
        // Name carries the timestamp, so name order is chronological too.
        Collections.sort(out, Comparator.comparing((TreeFile f) -> f.name));
        return out;
    }

    /** Delete oldest auto-backups beyond keep; returns how many were deleted. */
    private static int pruneTree(Context ctx, int keep) {
        List<TreeFile> files = listAutoBackups(ctx);
        int deleted = 0;
        while (files.size() > keep) {
            TreeFile oldest = files.remove(0);
            try {
                Uri tree = Uri.parse(treeUri(ctx));
                Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, oldest.docId);
                if (DocumentsContract.deleteDocument(ctx.getContentResolver(), doc)) {
                    deleted++;
                }
            } catch (Exception ignored) {
            }
        }
        return deleted;
    }
}
