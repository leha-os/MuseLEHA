package com.leha.museleha;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.CookieManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Download path (manual taps + auto-download). 1.2.0 replaces DownloadManager
 * (which renamed files by MIME type, losing e.g. ".apk" -> "muse.ai") with
 * an in-app downloader that keeps the original filename exactly:
 * Content-Disposition > URL last segment > validated suggestion, never the
 * domain, extension preserved/inferred, duplicates get " (1)" before the
 * extension, and an HTML login/error page is never saved as the file.
 * Saved to Downloads/MuseLEHA/<account name>/ via MediaStore (API 29+) or
 * the public Downloads folder (older). Runs in the account process so
 * CookieManager returns that account's cookies on every redirect hop.
 */
public final class Downloader {
    public static final int TYPE_DOC = 1;
    public static final int TYPE_IMAGE = 2;
    public static final int TYPE_VIDEO = 4;
    public static final int TYPE_AUDIO = 8;

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);

    /** One in-flight download per slot+URL: a double tap (or pointerup
     *  plus click) must not start the same file twice. Removed when the
     *  download finishes or finally fails, so retry still works. */
    private static final Set<String> IN_FLIGHT =
            java.util.Collections.synchronizedSet(new HashSet<>());

    private static boolean claimInFlight(int slot, String url) {
        return IN_FLIGHT.add(slot + "|" + url);
    }

    private Downloader() {}

    public static int typeGroupOf(String fileNameOrUrl) {
        String s = fileNameOrUrl == null ? "" : fileNameOrUrl.toLowerCase();
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        String ext = FileNames.extensionOf(s);
        switch (ext) {
            case "png": case "jpg": case "jpeg": case "gif": case "webp":
            case "svg": case "bmp": case "heic":
                return TYPE_IMAGE;
            case "mp4": case "mov": case "webm": case "mkv": case "avi": case "m4v":
                return TYPE_VIDEO;
            case "mp3": case "wav": case "m4a": case "ogg": case "flac": case "aac":
                return TYPE_AUDIO;
            default:
                return TYPE_DOC;
        }
    }

    public static String sanitize(String name, String fallback) {
        if (name == null || name.trim().isEmpty()) return fallback;
        String s = FileNames.sanitize(name);
        return "tep-tai-ve".equals(s) && fallback != null ? fallback : s;
    }

    public static String fileNameFromUrl(String url, String suggested) {
        return FileNames.resolve(null, url, suggested, null);
    }

    /**
     * Start a download for a slot. Returns the expected file name (the final
     * name is confirmed in the completion notification/log), or null if the
     * URL is unusable. Completion/failure is notified + logged here.
     */
    public static String enqueue(Context ctx, int slot, String url, String suggestedName,
                                 String mimeType, String userAgent) {
        return enqueue(ctx, slot, url, suggestedName, mimeType, userAgent, null);
    }

    public static String enqueue(Context ctx, int slot, String url, String suggestedName,
                                 String mimeType, String userAgent,
                                 String contentDisposition) {
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) {
            return null;
        }
        final Context app = ctx.getApplicationContext();
        final Store.Account account = Store.loadAccount(app, slot);
        final String suggested = DriveLinks.suggestedName(url, suggestedName);
        final String expected = FileNames.resolve(contentDisposition, url,
                suggested, mimeType);
        if (!claimInFlight(slot, url)) return expected;
        POOL.execute(() -> download(app, slot, account, url, suggested,
                mimeType, userAgent, contentDisposition, expected));
        return expected;
    }

    /** UI callbacks for manual downloads (progress / done / error+retry). */
    public interface Listener {
        void onProgress(String name, long done, long total);
        void onDone(String name, Uri uri, String mime);
        void onError(String name, String message, Runnable retry);
    }

    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());

    /** Manual tap download: always runs, ignores auto-download toggle/dedupe. */
    public static String enqueueManual(Context ctx, int slot, String url,
            String suggestedName, String mimeType, String userAgent,
            String contentDisposition, String referer, Listener listener) {
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) {
            return null;
        }
        final Context app = ctx.getApplicationContext();
        final Store.Account account = Store.loadAccount(app, slot);
        final String suggested = DriveLinks.suggestedName(url, suggestedName);
        final String expected = FileNames.resolve(contentDisposition, url,
                suggested, mimeType);
        if (!claimInFlight(slot, url)) {
            if (listener != null) {
                MAIN.post(() -> listener.onProgress(expected, 0, -1));
            }
            return expected;
        }
        POOL.execute(() -> download(app, slot, account, url, suggested,
                mimeType, userAgent, contentDisposition, expected,
                referer, listener));
        return expected;
    }

    /** Publish an already-downloaded temp file (blob/data payload). */
    public static void saveTempFile(Context ctx, int slot, File tmp,
            String suggestedName, String mimeType, Listener listener) {
        final Context app = ctx.getApplicationContext();
        final Store.Account account = Store.loadAccount(app, slot);
        POOL.execute(() -> {
            String folder = sanitize(account.displayName(), "Muse " + slot);
            String expected = FileNames.resolve(null, null, suggestedName, mimeType);
            try {
                if (tmp == null || !tmp.exists() || tmp.length() == 0) {
                    throw new Exception("Tệp rỗng");
                }
                byte[] head = readHead(tmp);
                String name = FileNames.resolveWithSniff(null, null,
                        suggestedName, mimeType, head);
                name = FileNames.dedupe(name, existingNames(app, folder));
                Uri uri = publish(app, folder, tmp, name, mimeType);
                tmp.delete();
                finishOk(app, slot, account, folder, name, uri,
                        mediaMime(mimeType, name), listener);
            } catch (Exception e) {
                if (tmp != null) tmp.delete();
                finishError(app, slot, account, expected, e, null, listener);
            }
        });
    }

    private static byte[] readHead(File f) throws Exception {
        byte[] head = new byte[64];
        int len = 0;
        try (InputStream in = new FileInputStream(f)) {
            int r;
            while (len < head.length && (r = in.read(head, len, head.length - len)) > 0) {
                len += r;
            }
        }
        return java.util.Arrays.copyOf(head, len);
    }

    private static void finishOk(Context ctx, int slot, Store.Account account,
            String folder, String name, Uri uri, String mime, Listener listener) {
        AutoLog.add(ctx, slot, "download", "Đã tải tệp: " + name);
        Notify.showDownloadDone(ctx, 2000 + slot, slot,
                "Đã tải tệp · " + account.displayName(),
                name + " → Downloads/MuseLEHA/" + folder + "/", uri, mime);
        if (listener != null) {
            MAIN.post(() -> listener.onDone(name, uri, mime));
        }
    }

    private static void finishError(Context ctx, int slot, Store.Account account,
            String expected, Exception e, Runnable retry, Listener listener) {
        finishError(ctx, slot, account, expected, e, retry, listener,
                null, null);
    }

    private static void finishError(Context ctx, int slot, Store.Account account,
            String expected, Exception e, Runnable retry, Listener listener,
            String retryUrl, String retryName) {
        String msg = e.getMessage() == null ? e.toString() : e.getMessage();
        AutoLog.add(ctx, slot, "download",
                "Tải thất bại: " + expected + " (" + msg + ")");
        // Same id as the progress/done notification: replaces the ongoing
        // spinner instead of leaving it stuck beside a second notice.
        Notify.showDownloadError(ctx, 2000 + slot, slot,
                "Tải tệp thất bại · " + account.displayName(),
                expected + " — " + msg, retryUrl, retryName);
        if (listener != null) {
            MAIN.post(() -> listener.onError(expected, msg, retry));
        }
    }

    /** Copy temp file into Downloads/MuseLEHA/<folder>/, return its Uri. */
    private static Uri publish(Context ctx, String folder, File tmp,
            String name, String contentType) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, name);
            values.put(MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/MuseLEHA/" + folder);
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            String mt = mediaMime(contentType, name);
            if (mt != null) values.put(MediaStore.Downloads.MIME_TYPE, mt);
            Uri uri = ctx.getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new Exception("Không tạo được tệp đích");
            try (InputStream in = new FileInputStream(tmp);
                 OutputStream o = ctx.getContentResolver().openOutputStream(uri)) {
                if (o == null) throw new Exception("Không mở được tệp đích");
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
                o.flush();
            } catch (Exception e) {
                try { ctx.getContentResolver().delete(uri, null, null); }
                catch (Exception ignored) {}
                throw e;
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Downloads.IS_PENDING, 0);
            ctx.getContentResolver().update(uri, done, null, null);
            return uri;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "MuseLEHA/" + folder);
        if (!dir.exists() && !dir.mkdirs()) {
            dir = new File(ctx.getExternalFilesDir(
                    Environment.DIRECTORY_DOWNLOADS), folder);
            if (!dir.exists()) dir.mkdirs();
        }
        File dest = new File(dir, name);
        try (InputStream in = new FileInputStream(tmp);
             OutputStream o = new FileOutputStream(dest)) {
            byte[] buf = new byte[64 * 1024];
            int r;
            while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
            o.flush();
        }
        return Uri.fromFile(dest);
    }

    private static void download(Context ctx, int slot, Store.Account account,
                                 String url, String suggested, String mimeType,
                                 String userAgent, String contentDisposition,
                                 String expected) {
        download(ctx, slot, account, url, suggested, mimeType, userAgent,
                contentDisposition, expected, null, null);
    }

    private static void download(Context ctx, int slot, Store.Account account,
                                 String url, String suggested, String mimeType,
                                 String userAgent, String contentDisposition,
                                 String expected, String referer,
                                 Listener listener) {
        // Retry queue: transient failures retry in background (2s/6s),
        // user is never blocked by a modal; final failure notifies with
        // a manual retry action.
        java.util.List<String> candidates = DriveLinks.isDriveFileUrl(url)
                ? DriveLinks.alternateUrls(url)
                : java.util.Collections.singletonList(url);
        // Every Drive endpoint once, then one full second round for a
        // transient network/5xx failure; a single URL gets 3 attempts.
        // Background only — the user is never blocked by a modal, and
        // final failure surfaces as chip + notification with retry.
        int maxAttempts = candidates.size() > 1
                ? candidates.size() * 2 : 3;
        try {
            for (int attempt = 1; ; attempt++) {
                String candidate = candidates.get(
                        (attempt - 1) % candidates.size());
                try {
                    downloadOnce(ctx, slot, account, candidate, suggested,
                            mimeType, userAgent, contentDisposition, expected,
                            referer, listener);
                    return;
                } catch (Retryable e) {
                    if (attempt >= maxAttempts) {
                        Runnable retry = () -> {
                            if (claimInFlight(slot, url)) {
                                POOL.execute(() -> download(ctx, slot, account,
                                        url, suggested, mimeType, userAgent,
                                        contentDisposition, expected, referer,
                                        listener));
                            }
                        };
                        IN_FLIGHT.remove(slot + "|" + url);
                        finishError(ctx, slot, account, expected, e, retry,
                                listener, url, suggested);
                        return;
                    }
                    long wait = attempt % candidates.size() != 0 ? 350
                            : attempt <= candidates.size() ? 2000 : 6000;
                    try { Thread.sleep(wait); }
                    catch (InterruptedException ie) { return; }
                }
            }
        } finally {
            IN_FLIGHT.remove(slot + "|" + url);
        }
    }

    private static final class Retryable extends Exception {
        Retryable(String m) { super(m); }
    }

    private static void downloadOnce(Context ctx, int slot,
                                 Store.Account account,
                                 String url, String suggested, String mimeType,
                                 String userAgent, String contentDisposition,
                                 String expected, String referer,
                                 Listener listener) throws Retryable {
        String folder = sanitize(account.displayName(), "Muse " + slot);
        HttpURLConnection conn = null;
        Uri mediaUri = null;
        File legacyFile = null;
        try {
            String current = DriveLinks.directDownloadUrl(url);
            java.util.Map<String, String> jar = new java.util.LinkedHashMap<>();
            for (int hop = 0; hop <= 10; hop++) {
                conn = (HttpURLConnection) new URL(current).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("Accept", "*/*");
                if (userAgent != null) conn.setRequestProperty("User-Agent", userAgent);
                if (referer != null && referer.startsWith("http")) {
                    conn.setRequestProperty("Referer", referer);
                }
                String cookie = CookieManager.getInstance().getCookie(current);
                StringBuilder ck = new StringBuilder();
                if (cookie != null) ck.append(cookie);
                for (java.util.Map.Entry<String, String> e : jar.entrySet()) {
                    if (ck.length() > 0) ck.append("; ");
                    ck.append(e.getKey()).append('=').append(e.getValue());
                }
                if (ck.length() > 0) {
                    conn.setRequestProperty("Cookie", ck.toString());
                }
                int code = conn.getResponseCode();
                for (java.util.Map.Entry<String, java.util.List<String>> h
                        : conn.getHeaderFields().entrySet()) {
                    if (h.getKey() != null
                            && h.getKey().equalsIgnoreCase("Set-Cookie")) {
                        for (String v : h.getValue()) {
                            String pair = v.split(";", 2)[0];
                            int eqi = pair.indexOf('=');
                            if (eqi > 0) jar.put(pair.substring(0, eqi).trim(),
                                    pair.substring(eqi + 1).trim());
                            try {
                                CookieManager.getInstance()
                                        .setCookie(current, v);
                            } catch (Exception ignored) {}
                        }
                    }
                }
                String ct0 = conn.getContentType();
                if (code >= 200 && code < 300 && ct0 != null
                        && ct0.contains("text/html")) {
                    String html;
                    try (InputStream in = conn.getInputStream()) {
                        java.io.ByteArrayOutputStream bos =
                                new java.io.ByteArrayOutputStream();
                        byte[] b = new byte[8192]; int r;
                        while ((r = in.read(b)) > 0 && bos.size() < 1048576) {
                            bos.write(b, 0, r);
                        }
                        html = bos.toString("UTF-8");
                    }
                    String next = DriveLinks.confirmUrlFromHtml(html, current);
                    boolean login = DriveLinks.isLoginUrl(current)
                            || html.contains("accounts.google.com/ServiceLogin");
                    conn.disconnect(); conn = null;
                    if (next == null || next.equals(current)) {
                        if (login && DriveLinks.isDriveUrl(url)) {
                            throw new Retryable("Google Drive yêu cầu "
                                    + "đăng nhập cho tệp này, đang thử "
                                    + "đường tải khác");
                        }
                        // HTML is never the file (login/confirm/error):
                        // fail this endpoint so the caller tries the
                        // next Drive endpoint / retries in background.
                        throw new Retryable(DriveLinks.isDriveUrl(url)
                                ? "Google Drive chưa trả tệp, đang thử "
                                  + "đường tải khác"
                                : "Máy chủ trả trang HTML (đăng nhập/lỗi), "
                                  + "không lưu thành tệp " + expected);
                    }
                    current = next;
                    continue;
                }
                if (code >= 300 && code < 400) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    conn = null;
                    if (loc == null) throw new Exception("HTTP " + code);
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
                break;
            }
            if (conn == null) throw new Exception("Quá nhiều chuyển hướng");

            String cd = conn.getHeaderField("Content-Disposition");
            if (cd == null) cd = contentDisposition;
            String contentType = conn.getContentType();
            String hinted = FileNames.resolve(cd, current, suggested,
                    contentType != null ? contentType : mimeType);
            // Stage to a temp file first: Muse endpoints often send
            // application/octet-stream with no filename, and inserting into
            // MediaStore with no extension made Android append ".bin"
            // (1.4.1 bug). Sniff magic bytes, resolve the real name/ext,
            // only then publish to Downloads.
            File tmp = File.createTempFile("dl-", ".part", ctx.getCacheDir());
            legacyFile = tmp; // deleted on failure below
            long total = 0;
            long contentLength = conn.getContentLengthLong();
            if (listener != null) {
                MAIN.post(() -> listener.onProgress(hinted, 0, contentLength));
            }
            Notify.showProgress(ctx, 2000 + slot, slot,
                    "Đang tải · " + account.displayName(), hinted, 0, contentLength);
            long lastNotify = 0;
            byte[] head = new byte[64];
            int headLen = 0;
            try (InputStream in = conn.getInputStream();
                 OutputStream o = new FileOutputStream(tmp)) {
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) {
                    if (headLen < head.length) {
                        int c = Math.min(r, head.length - headLen);
                        System.arraycopy(buf, 0, head, headLen, c);
                        headLen += c;
                    }
                    o.write(buf, 0, r);
                    total += r;
                    long now = System.currentTimeMillis();
                    if (now - lastNotify > 400) {
                        lastNotify = now;
                        final long doneNow = total;
                        if (listener != null) {
                            MAIN.post(() -> listener.onProgress(
                                    hinted, doneNow, contentLength));
                        }
                        Notify.showProgress(ctx, 2000 + slot, slot,
                                "Đang tải · " + account.displayName(),
                                hinted, doneNow, contentLength);
                    }
                }
                o.flush();
            }
            if (total == 0) throw new Exception("Tệp rỗng");
            byte[] headBytes = java.util.Arrays.copyOf(head, headLen);
            String sniffed = FileNames.sniffExtension(headBytes, hinted);
            if ("html".equals(sniffed)
                    && FileNames.isHtmlMismatch("text/html", hinted)) {
                throw new Exception("Máy chủ trả trang HTML (đăng nhập/lỗi), "
                        + "không lưu thành tệp " + hinted);
            }
            if (FileNames.isHtmlMismatch(contentType, hinted)
                    && sniffed.isEmpty()) {
                throw new Exception("Máy chủ trả trang HTML (đăng nhập/lỗi), "
                        + "không lưu thành tệp " + hinted);
            }
            String name = FileNames.resolveWithSniff(cd, current, suggested,
                    contentType != null ? contentType : mimeType, headBytes);
            name = FileNames.dedupe(name, existingNames(ctx, folder));

            mediaUri = publish(ctx, folder, tmp, name, contentType);
            tmp.delete();
            legacyFile = null;
            finishOk(ctx, slot, account, folder, name, mediaUri,
                    mediaMime(contentType, name), listener);
        } catch (Retryable e) {
            if (legacyFile != null) legacyFile.delete();
            throw e;
        } catch (Exception e) {
            if (mediaUri != null) {
                try { ctx.getContentResolver().delete(mediaUri, null, null); }
                catch (Exception ignored) {}
            }
            if (legacyFile != null) legacyFile.delete();
            throw new Retryable(e.getMessage() == null
                    ? e.toString() : e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Names already present in Downloads/MuseLEHA/<folder>/ for dedupe. */
    private static Set<String> existingNames(Context ctx, String folder) {
        Set<String> names = new HashSet<>();
        if (Build.VERSION.SDK_INT >= 29) {
            String rel = Environment.DIRECTORY_DOWNLOADS + "/MuseLEHA/" + folder + "/";
            try (Cursor c = ctx.getContentResolver().query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Downloads.DISPLAY_NAME},
                    MediaStore.Downloads.RELATIVE_PATH + "=?",
                    new String[]{rel}, null)) {
                if (c != null) {
                    while (c.moveToNext()) names.add(c.getString(0));
                }
            } catch (Exception ignored) {
            }
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "MuseLEHA/" + folder);
            String[] list = dir.list();
            if (list != null) {
                for (String n : list) names.add(n);
            }
        }
        return names;
    }

    /**
     * MIME for MediaStore: use the real type for the extension so the system
     * does not rename the file; octet-stream for apk/zip keeps the name.
     */
    private static String mediaMime(String contentType, String name) {
        String ext = FileNames.extensionOf(name);
        switch (ext) {
            case "apk": return "application/vnd.android.package-archive";
            case "zip": return "application/zip";
            case "pdf": return "application/pdf";
            case "png": return "image/png";
            case "jpg": case "jpeg": return "image/jpeg";
            case "gif": return "image/gif";
            case "webp": return "image/webp";
            case "mp4": return "video/mp4";
            case "mp3": return "audio/mpeg";
            case "txt": return "text/plain";
            case "md": return "text/markdown";
            case "csv": return "text/csv";
            case "json": return "application/json";
            case "docx": return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xlsx": return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "pptx": return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "doc": return "application/msword";
            case "xls": return "application/vnd.ms-excel";
            case "rar": return "application/vnd.rar";
            case "7z": return "application/x-7z-compressed";
            case "gz": return "application/gzip";
            case "mov": return "video/quicktime";
            case "webm": return "video/webm";
            case "wav": return "audio/wav";
            case "ogg": return "audio/ogg";
            case "flac": return "audio/flac";
            case "exe": return "application/vnd.microsoft.portable-executable";
            default:
                if (contentType != null && !contentType.contains("text/html")
                        && !contentType.contains("octet-stream")) {
                    int semi = contentType.indexOf(';');
                    return (semi >= 0 ? contentType.substring(0, semi)
                            : contentType).trim();
                }
                return null; // never octet-stream: MediaStore would add .bin
        }
    }


    /** Rename existing .bin/.tmp files in Downloads/MuseLEHA/<folder>/ by
     *  sniffing content. Returns count fixed. Best-effort, MediaStore rename. */
    public static int fixBinFiles(Context ctx, String folder) {
        int fixed = 0;
        if (Build.VERSION.SDK_INT < 29) return 0;
        String rel = Environment.DIRECTORY_DOWNLOADS + "/MuseLEHA/" + folder + "/";
        Set<String> existing = existingNames(ctx, folder);
        try (Cursor c = ctx.getContentResolver().query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Downloads._ID,
                        MediaStore.Downloads.DISPLAY_NAME},
                MediaStore.Downloads.RELATIVE_PATH + "=?",
                new String[]{rel}, null)) {
            if (c == null) return 0;
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String name = c.getString(1);
                if (name == null || !FileNames.isGenericExtension(
                        FileNames.extensionOf(name))) continue;
                Uri uri = android.content.ContentUris.withAppendedId(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI, id);
                byte[] head = new byte[64];
                int len = 0;
                try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                    if (in != null) len = in.read(head);
                } catch (Exception ignored) {}
                if (len <= 0) continue;
                String fixedName = FileNames.applySniffed(name,
                        java.util.Arrays.copyOf(head, len), name);
                if (fixedName.equals(name)) continue;
                fixedName = FileNames.dedupe(fixedName, existing);
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, fixedName);
                String mt = mediaMime(null, fixedName);
                if (mt != null) v.put(MediaStore.Downloads.MIME_TYPE, mt);
                try {
                    if (ctx.getContentResolver().update(uri, v, null, null) > 0) {
                        existing.add(fixedName);
                        fixed++;
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return fixed;
    }

    // ---------- persistent auto-download dedupe ----------

    private static File seenFile(Context ctx, int slot) {
        return new File(ctx.getFilesDir(), "dlseen-" + Store.suffix(slot) + ".json");
    }

    /** @return true if this URL is new for the account (and records it). */
    public static synchronized boolean markSeenIfNew(Context ctx, int slot, String url) {
        List<String> seen = new ArrayList<>();
        JSONObject root = Store.readJson(seenFile(ctx, slot));
        JSONArray arr = root != null ? root.optJSONArray("urls") : null;
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) seen.add(arr.optString(i));
        }
        if (seen.contains(url)) return false;
        seen.add(url);
        while (seen.size() > 500) seen.remove(0);
        try {
            JSONArray out = new JSONArray();
            for (String u : seen) out.put(u);
            JSONObject o = new JSONObject();
            o.put("urls", out);
            Store.writeJson(seenFile(ctx, slot), o);
        } catch (Exception ignored) {
        }
        return true;
    }
}
