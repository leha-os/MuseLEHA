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

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Download path (manual taps + auto-download), 1.9.6 "one tap, silent,
 * fast" rules from the owner:
 *  - Tapping any file link starts the download immediately. NOTHING is
 *    shown inside the app: no chip, no sheet, no toast, and a finished
 *    APK does not auto-open the installer. The only surface is one
 *    silent ongoing notification in the status-bar shade (progress,
 *    then done/error; tapping it opens the file / retries).
 *  - That notification is posted at tap time, before any network
 *    round-trip, and every download gets its OWN notification id
 *    (1.9.5 reused one id per account, so parallel downloads hid
 *    each other and looked stuck).
 *  - Files >= 4 MB download over 4 parallel Range connections when
 *    the server honours Range (probed with a 1-byte request first,
 *    chunked with per-chunk resume/retry); otherwise one stream.
 *  - Deterministic failures (HTML login page, 4xx) fail fast to the
 *    notification instead of cycling every Drive endpoint twice;
 *    only transient network/5xx/429 failures retry in background.
 * Filename rules are unchanged: Content-Disposition > URL segment >
 * validated suggestion, never the domain, extension preserved,
 * duplicates get " (1)", an HTML page is never saved as the file.
 * Saved to Downloads/MuseLEHA/<account name>/ via MediaStore
 * (API 29+) or the public Downloads folder (older). Runs in the
 * account process so CookieManager returns that account's cookies.
 */
public final class Downloader {
    public static final int TYPE_DOC = 1;
    public static final int TYPE_IMAGE = 2;
    public static final int TYPE_VIDEO = 4;
    public static final int TYPE_AUDIO = 8;

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final ExecutorService RANGE_POOL =
            Executors.newFixedThreadPool(8);
    private static final long RANGE_MIN_BYTES = 4L * 1024 * 1024;
    private static final int RANGE_WORKERS = 4;
    private static final int BUFFER = 256 * 1024;

    private static final Set<String> IN_FLIGHT =
            java.util.Collections.synchronizedSet(new HashSet<>());
    private static final AtomicInteger NOTIFY_SEQ = new AtomicInteger();

    static int nextNotifyId(int slot) {
        return 200000 + slot * 10000
                + (NOTIFY_SEQ.incrementAndGet() % 9000);
    }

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

    /** Kept for API compatibility; the account UI passes null since
     *  1.9.6 (nothing is shown inside the app). */
    public interface Listener {
        void onProgress(String name, long done, long total);
        void onDone(String name, Uri uri, String mime);
        void onError(String name, String message, Runnable retry);
    }

    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private static final class Progress {
        final Context ctx;
        final int slot;
        final Store.Account account;
        final int notifyId;
        volatile String name;
        private long lastAt;
        private int lastPct = -2;

        Progress(Context ctx, int slot, Store.Account account,
                 int notifyId, String name) {
            this.ctx = ctx;
            this.slot = slot;
            this.account = account;
            this.notifyId = notifyId;
            this.name = name;
        }

        synchronized void report(long done, long total, boolean force) {
            long now = System.currentTimeMillis();
            int pct = total > 0
                    ? (int) Math.min(100, done * 100 / total) : -1;
            if (!force && now - lastAt < 700 && pct == lastPct) return;
            if (!force && now - lastAt < 350) return;
            lastAt = now;
            lastPct = pct;
            Notify.showProgress(ctx, notifyId, slot,
                    "Đang tải · " + account.displayName(),
                    name, done, total);
        }
    }

    public static String enqueue(Context ctx, int slot, String url,
            String suggestedName, String mimeType, String userAgent) {
        return start(ctx, slot, url, suggestedName, mimeType, userAgent,
                null, null, null);
    }

    public static String enqueue(Context ctx, int slot, String url,
            String suggestedName, String mimeType, String userAgent,
            String contentDisposition) {
        return start(ctx, slot, url, suggestedName, mimeType, userAgent,
                contentDisposition, null, null);
    }

    public static String enqueueManual(Context ctx, int slot, String url,
            String suggestedName, String mimeType, String userAgent,
            String contentDisposition, String referer, Listener listener) {
        return start(ctx, slot, url, suggestedName, mimeType, userAgent,
                contentDisposition, referer, listener);
    }

    private static String start(Context ctx, int slot, String url,
            String suggestedName, String mimeType, String userAgent,
            String contentDisposition, String referer, Listener listener) {
        if (url == null || !(url.startsWith("https://")
                || url.startsWith("http://"))) {
            return null;
        }
        final Context app = ctx.getApplicationContext();
        final Store.Account account = Store.loadAccount(app, slot);
        final String suggested = DriveLinks.suggestedName(url, suggestedName);
        final String expected = FileNames.resolve(contentDisposition, url,
                suggested, mimeType);
        if (!claimInFlight(slot, url)) return expected;
        final Progress progress = new Progress(app, slot, account,
                nextNotifyId(slot), expected);
        // Shade notification NOW, at tap time — before DNS/TLS/headers.
        progress.report(0, -1, true);
        POOL.execute(() -> {
            markSeenIfNew(app, slot, url);
            download(app, slot, account, url, suggested, mimeType,
                    userAgent, contentDisposition, expected, referer,
                    listener, progress);
        });
        return expected;
    }

    public static int startBlobProgress(Context ctx, int slot, String name) {
        Context app = ctx.getApplicationContext();
        Store.Account account = Store.loadAccount(app, slot);
        int id = nextNotifyId(slot);
        Notify.showProgress(app, id, slot,
                "Đang tải · " + account.displayName(),
                fileNameFromUrl(null, name), 0, -1);
        return id;
    }

    public static void updateBlobProgress(Context ctx, int slot, int notifyId,
            String name, long done) {
        Context app = ctx.getApplicationContext();
        Store.Account account = Store.loadAccount(app, slot);
        Notify.showProgress(app, notifyId, slot,
                "Đang tải · " + account.displayName(),
                fileNameFromUrl(null, name), done, -1);
    }

    public static void saveTempFile(Context ctx, int slot, File tmp,
            String suggestedName, String mimeType, Listener listener) {
        saveTempFile(ctx, slot, tmp, suggestedName, mimeType, listener, 0);
    }

    public static void saveTempFile(Context ctx, int slot, File tmp,
            String suggestedName, String mimeType, Listener listener,
            int notifyId) {
        saveTempFileTo(ctx, slot, tmp, suggestedName, mimeType,
                listener, notifyId, "");
    }

    /** Save into Downloads/MuseLEHA/<account>/<subfolder>/ (1.9.15
     *  channel batches: one folder per channel). */
    public static void saveTempFileTo(Context ctx, int slot, File tmp,
            String suggestedName, String mimeType, Listener listener,
            int notifyId, String subfolder) {
        final Context app = ctx.getApplicationContext();
        final Store.Account account = Store.loadAccount(app, slot);
        final int id = notifyId > 0 ? notifyId : nextNotifyId(slot);
        POOL.execute(() -> {
            String folder = sanitize(account.displayName(), "Muse " + slot);
            if (subfolder != null && !subfolder.trim().isEmpty()) {
                folder = folder + "/" + sanitize(subfolder.trim(),
                        "Kenh");
            }
            String expected = FileNames.resolve(null, null,
                    suggestedName, mimeType);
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
                        mediaMime(mimeType, name), listener, id);
            } catch (Exception e) {
                if (tmp != null) tmp.delete();
                finishError(app, slot, account, expected, e, null,
                        listener, null, null, id);
            }
        });
    }

    private static byte[] readHead(File f) throws Exception {
        byte[] head = new byte[64];
        int len = 0;
        try (InputStream in = new FileInputStream(f)) {
            int r;
            while (len < head.length
                    && (r = in.read(head, len, head.length - len)) > 0) {
                len += r;
            }
        }
        return java.util.Arrays.copyOf(head, len);
    }

    private static void finishOk(Context ctx, int slot,
            Store.Account account, String folder, String name, Uri uri,
            String mime, Listener listener, int notifyId) {
        AutoLog.add(ctx, slot, "download", "Đã tải tệp: " + name);
        Notify.showDownloadDone(ctx, notifyId, slot,
                "Đã tải tệp · " + account.displayName(),
                name + " → Downloads/MuseLEHA/" + folder + "/", uri, mime);
        if (listener != null) {
            MAIN.post(() -> listener.onDone(name, uri, mime));
        }
    }

    private static void finishError(Context ctx, int slot,
            Store.Account account, String expected, Exception e,
            Runnable retry, Listener listener, String retryUrl,
            String retryName, int notifyId) {
        String msg = e.getMessage() == null ? e.toString() : e.getMessage();
        AutoLog.add(ctx, slot, "download",
                "Tải thất bại: " + expected + " (" + msg + ")");
        Notify.showDownloadError(ctx, notifyId, slot,
                "Tải tệp thất bại · " + account.displayName(),
                expected + " — " + msg, retryUrl, retryName);
        if (listener != null) {
            MAIN.post(() -> listener.onError(expected, msg, retry));
        }
    }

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
                 OutputStream o = new BufferedOutputStream(
                         ctx.getContentResolver().openOutputStream(uri),
                         BUFFER)) {
                byte[] buf = new byte[BUFFER];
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
             OutputStream o = new BufferedOutputStream(
                     new FileOutputStream(dest), BUFFER)) {
            byte[] buf = new byte[BUFFER];
            int r;
            while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
            o.flush();
        }
        return Uri.fromFile(dest);
    }

    private static void download(Context ctx, int slot,
            Store.Account account, String url, String suggested,
            String mimeType, String userAgent, String contentDisposition,
            String expected, String referer, Listener listener,
            Progress progress) {
        List<String> candidates = DriveLinks.isDriveFileUrl(url)
                ? DriveLinks.alternateUrls(url)
                : java.util.Collections.singletonList(url);
        int candidateIdx = 0;
        int transientRetries = 0;
        try {
            while (true) {
                try {
                    downloadOnce(ctx, slot, account,
                            candidates.get(candidateIdx), url, suggested,
                            mimeType, userAgent, contentDisposition,
                            expected, referer, listener, progress,
                            transientRetries == 0);
                    return;
                } catch (Retryable e) {
                    if (e.tryNextCandidate
                            && candidateIdx + 1 < candidates.size()) {
                        candidateIdx++;
                        if (!sleep(200)) return;
                        continue;
                    }
                    if (e.transientFailure && transientRetries < 2) {
                        transientRetries++;
                        progress.report(0, -1, true);
                        if (!sleep(1200L * transientRetries)) return;
                        continue;
                    }
                    Runnable retry = () -> start(ctx, slot, url, suggested,
                            mimeType, userAgent, contentDisposition,
                            referer, listener);
                    IN_FLIGHT.remove(slot + "|" + url);
                    finishError(ctx, slot, account, expected, e, retry,
                            listener, url, suggested, progress.notifyId);
                    return;
                }
            }
        } finally {
            IN_FLIGHT.remove(slot + "|" + url);
        }
    }

    private static boolean sleep(long ms) {
        try {
            Thread.sleep(ms);
            return true;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static final class Retryable extends Exception {
        final boolean transientFailure;
        final boolean tryNextCandidate;

        Retryable(String m, boolean transientFailure,
                  boolean tryNextCandidate) {
            super(m);
            this.transientFailure = transientFailure;
            this.tryNextCandidate = tryNextCandidate;
        }
    }

    private static HttpURLConnection open(String url, String userAgent,
            String referer, Map<String, String> jar, String range)
            throws Exception {
        HttpURLConnection conn =
                (HttpURLConnection) new URL(url).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(45000);
        conn.setUseCaches(false);
        conn.setRequestProperty("Accept", "*/*");
        conn.setRequestProperty("Accept-Encoding", "identity");
        if (userAgent != null) {
            conn.setRequestProperty("User-Agent", userAgent);
        }
        if (referer != null && referer.startsWith("http")) {
            conn.setRequestProperty("Referer", referer);
        }
        if (range != null) conn.setRequestProperty("Range", range);
        String cookie = CookieManager.getInstance().getCookie(url);
        StringBuilder ck = new StringBuilder();
        if (cookie != null) ck.append(cookie);
        synchronized (jar) {
            for (Map.Entry<String, String> e : jar.entrySet()) {
                if (ck.length() > 0) ck.append("; ");
                ck.append(e.getKey()).append('=').append(e.getValue());
            }
        }
        if (ck.length() > 0) conn.setRequestProperty("Cookie", ck.toString());
        return conn;
    }

    private static void collectCookies(HttpURLConnection conn, String url,
            Map<String, String> jar) {
        for (Map.Entry<String, List<String>> h
                : conn.getHeaderFields().entrySet()) {
            if (h.getKey() != null
                    && h.getKey().equalsIgnoreCase("Set-Cookie")) {
                for (String v : h.getValue()) {
                    String pair = v.split(";", 2)[0];
                    int eqi = pair.indexOf('=');
                    if (eqi > 0) {
                        synchronized (jar) {
                            jar.put(pair.substring(0, eqi).trim(),
                                    pair.substring(eqi + 1).trim());
                        }
                    }
                    try {
                        CookieManager.getInstance().setCookie(url, v);
                    } catch (Exception ignored) {}
                }
            }
        }
    }

    private static void downloadOnce(Context ctx, int slot,
            Store.Account account, String candidateUrl, String originalUrl,
            String suggested, String mimeType, String userAgent,
            String contentDisposition, String expected, String referer,
            Listener listener, Progress progress, boolean allowRange)
            throws Retryable {
        String folder = sanitize(account.displayName(), "Muse " + slot);
        HttpURLConnection conn = null;
        Uri mediaUri = null;
        File tmp = null;
        try {
            String current = DriveLinks.directDownloadUrl(candidateUrl);
            Map<String, String> jar = new LinkedHashMap<>();
            for (int hop = 0; hop <= 10; hop++) {
                conn = open(current, userAgent, referer, jar, null);
                int code = conn.getResponseCode();
                collectCookies(conn, current, jar);
                String ct0 = conn.getContentType();
                if (code >= 200 && code < 300 && ct0 != null
                        && ct0.contains("text/html")) {
                    String html = readHtml(conn);
                    String next = DriveLinks.confirmUrlFromHtml(html, current);
                    boolean login = DriveLinks.isLoginUrl(current)
                            || html.contains("accounts.google.com/ServiceLogin");
                    conn.disconnect();
                    conn = null;
                    if (next == null || next.equals(current)) {
                        if (DriveLinks.isDriveUrl(originalUrl)) {
                            throw new Retryable(login
                                    ? "Google Drive yêu cầu đăng nhập cho tệp này"
                                    : "Google Drive chưa trả tệp",
                                    false, true);
                        }
                        throw new Retryable(
                                "Máy chủ trả trang HTML (đăng nhập/lỗi), "
                                        + "không lưu thành tệp " + expected,
                                false, false);
                    }
                    current = next;
                    continue;
                }
                if (code >= 300 && code < 400) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    conn = null;
                    if (loc == null) {
                        throw new Retryable("HTTP " + code, false, true);
                    }
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code < 200 || code >= 300) {
                    boolean transientCode = code == 408 || code == 429
                            || code >= 500;
                    throw new Retryable("HTTP " + code, transientCode,
                            DriveLinks.isDriveUrl(originalUrl));
                }
                break;
            }
            if (conn == null) {
                throw new Retryable("Quá nhiều chuyển hướng", false, true);
            }

            String cd = conn.getHeaderField("Content-Disposition");
            if (cd == null) cd = contentDisposition;
            String contentType = conn.getContentType();
            String hinted = FileNames.resolve(cd, current, suggested,
                    contentType != null ? contentType : mimeType);
            progress.name = hinted;
            long contentLength = conn.getContentLengthLong();
            progress.report(0, contentLength, true);
            if (listener != null) {
                MAIN.post(() -> listener.onProgress(hinted, 0,
                        contentLength));
            }

            tmp = File.createTempFile("dl-", ".part", ctx.getCacheDir());
            String encoding = conn.getHeaderField("Content-Encoding");
            boolean identity = encoding == null
                    || encoding.equalsIgnoreCase("identity");
            String rangeUrl = null;
            if (allowRange && identity
                    && contentLength >= RANGE_MIN_BYTES) {
                rangeUrl = probeRange(current, contentLength, userAgent,
                        referer, jar);
            }
            long total;
            if (rangeUrl != null) {
                conn.disconnect();
                conn = null;
                total = downloadParallel(rangeUrl, tmp, contentLength,
                        userAgent, referer, jar, progress);
            } else {
                total = downloadStream(conn, tmp, contentLength, progress);
                conn.disconnect();
                conn = null;
            }
            if (total == 0) {
                throw new Retryable("Tệp rỗng", true, false);
            }
            if (contentLength > 0 && total < contentLength) {
                throw new Retryable("Tải chưa đủ tệp (" + total + "/"
                        + contentLength + " byte)", true, false);
            }

            byte[] headBytes = readHead(tmp);
            String sniffed = FileNames.sniffExtension(headBytes, hinted);
            if ("html".equals(sniffed)
                    && FileNames.isHtmlMismatch("text/html", hinted)) {
                throw new Retryable(
                        "Máy chủ trả trang HTML (đăng nhập/lỗi), "
                                + "không lưu thành tệp " + hinted,
                        false, false);
            }
            if (FileNames.isHtmlMismatch(contentType, hinted)
                    && sniffed.isEmpty()) {
                throw new Retryable(
                        "Máy chủ trả trang HTML (đăng nhập/lỗi), "
                                + "không lưu thành tệp " + hinted,
                        false, false);
            }
            String name = FileNames.resolveWithSniff(cd, current, suggested,
                    contentType != null ? contentType : mimeType, headBytes);
            name = FileNames.dedupe(name, existingNames(ctx, folder));
            mediaUri = publish(ctx, folder, tmp, name, contentType);
            tmp.delete();
            tmp = null;
            finishOk(ctx, slot, account, folder, name, mediaUri,
                    mediaMime(contentType, name), listener,
                    progress.notifyId);
        } catch (Retryable e) {
            if (tmp != null) tmp.delete();
            throw e;
        } catch (Exception e) {
            if (mediaUri != null) {
                try { ctx.getContentResolver().delete(mediaUri, null, null); }
                catch (Exception ignored) {}
            }
            if (tmp != null) tmp.delete();
            throw new Retryable(e.getMessage() == null
                    ? e.toString() : e.getMessage(), true, false);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readHtml(HttpURLConnection conn) throws Exception {
        try (InputStream in = conn.getInputStream()) {
            java.io.ByteArrayOutputStream bos =
                    new java.io.ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int r;
            while ((r = in.read(b)) > 0 && bos.size() < 1048576) {
                bos.write(b, 0, r);
                if (bos.size() > 4096) {
                    String soFar = bos.toString("UTF-8");
                    if (soFar.contains("download-form")
                            && soFar.contains("</form>")) {
                        return soFar;
                    }
                }
            }
            return bos.toString("UTF-8");
        }
    }

    private static long downloadStream(HttpURLConnection conn, File tmp,
            long contentLength, Progress progress) throws Exception {
        long total = 0;
        try (InputStream in = conn.getInputStream();
             OutputStream o = new BufferedOutputStream(
                     new FileOutputStream(tmp), BUFFER)) {
            byte[] buf = new byte[BUFFER];
            int r;
            while ((r = in.read(buf)) > 0) {
                o.write(buf, 0, r);
                total += r;
                progress.report(total, contentLength, false);
            }
            o.flush();
        }
        return total;
    }

    private static String probeRange(String url, long contentLength,
            String userAgent, String referer, Map<String, String> jar) {
        String current = url;
        for (int hop = 0; hop <= 3; hop++) {
            HttpURLConnection c = null;
            try {
                c = open(current, userAgent, referer, jar, "bytes=0-0");
                int code = c.getResponseCode();
                collectCookies(c, current, jar);
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) return null;
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code != 206) return null;
                String cr = c.getHeaderField("Content-Range");
                if (cr != null) {
                    int slash = cr.lastIndexOf('/');
                    if (slash >= 0) {
                        String tot = cr.substring(slash + 1).trim();
                        if (!"*".equals(tot)
                                && Long.parseLong(tot) != contentLength) {
                            return null;
                        }
                    }
                }
                try (InputStream in = c.getInputStream()) {
                    in.read(new byte[64]);
                } catch (Exception ignored) {}
                return current;
            } catch (Exception e) {
                return null;
            } finally {
                if (c != null) c.disconnect();
            }
        }
        return null;
    }

    private static long downloadParallel(String url, File tmp, long total,
            String userAgent, String referer, Map<String, String> jar,
            Progress progress) throws Exception {
        long chunkSize = Math.max(1024L * 1024,
                Math.min(8L * 1024 * 1024, total / 16));
        int chunks = (int) ((total + chunkSize - 1) / chunkSize);
        AtomicInteger nextChunk = new AtomicInteger();
        AtomicLong done = new AtomicLong();
        AtomicReference<Exception> failure = new AtomicReference<>();
        try (RandomAccessFile raf = new RandomAccessFile(tmp, "rw")) {
            raf.setLength(total);
            FileChannel channel = raf.getChannel();
            int workers = Math.min(RANGE_WORKERS, chunks);
            List<Future<?>> futures = new ArrayList<>();
            for (int w = 0; w < workers; w++) {
                futures.add(RANGE_POOL.submit(() -> {
                    while (failure.get() == null) {
                        int idx = nextChunk.getAndIncrement();
                        if (idx >= chunks) return null;
                        long start = idx * chunkSize;
                        long end = Math.min(total - 1,
                                start + chunkSize - 1);
                        try {
                            downloadChunk(url, channel, start, end,
                                    userAgent, referer, jar, done,
                                    total, progress);
                        } catch (Exception e) {
                            failure.compareAndSet(null, e);
                            return null;
                        }
                    }
                    return null;
                }));
            }
            for (Future<?> f : futures) f.get();
            channel.force(false);
        }
        if (failure.get() != null) throw failure.get();
        if (done.get() != total) {
            throw new java.io.IOException("Tải song song chưa đủ tệp ("
                    + done.get() + "/" + total + " byte)");
        }
        progress.report(total, total, true);
        return total;
    }

    private static void downloadChunk(String url, FileChannel channel,
            long start, long end, String userAgent, String referer,
            Map<String, String> jar, AtomicLong done, long total,
            Progress progress) throws Exception {
        long want = end - start + 1;
        long written = 0;
        Exception last = null;
        for (int attempt = 1; attempt <= 3 && written < want; attempt++) {
            HttpURLConnection c = null;
            try {
                c = open(url, userAgent, referer, jar,
                        "bytes=" + (start + written) + "-" + end);
                int code = c.getResponseCode();
                collectCookies(c, url, jar);
                if (code != 206) {
                    throw new java.io.IOException("HTTP " + code
                            + " khi tải song song");
                }
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[BUFFER];
                    int r;
                    while (written < want && (r = in.read(buf, 0,
                            (int) Math.min(buf.length, want - written))) > 0) {
                        ByteBuffer bb = ByteBuffer.wrap(buf, 0, r);
                        long pos = start + written;
                        while (bb.hasRemaining()) {
                            pos += channel.write(bb, pos);
                        }
                        written += r;
                        progress.report(done.addAndGet(r), total, false);
                    }
                }
                if (written < want) {
                    throw new java.io.IOException("Đứt giữa chừng");
                }
            } catch (Exception e) {
                last = e;
                if (attempt < 3) sleep(300L * attempt);
            } finally {
                if (c != null) c.disconnect();
            }
        }
        if (written < want) {
            throw last != null ? last
                    : new java.io.IOException("Không tải được một đoạn tệp");
        }
    }

    private static Set<String> existingNames(Context ctx, String folder) {
        Set<String> names = new HashSet<>();
        if (Build.VERSION.SDK_INT >= 29) {
            String rel = Environment.DIRECTORY_DOWNLOADS
                    + "/MuseLEHA/" + folder + "/";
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
            case "exe": case "msi":
                return "application/vnd.microsoft.portable-executable";
            case "dmg": return "application/x-apple-diskimage";
            case "iso": return "application/x-iso9660-image";
            case "epub": return "application/epub+zip";
            default:
                if (contentType != null && !contentType.contains("text/html")
                        && !contentType.contains("octet-stream")) {
                    int semi = contentType.indexOf(';');
                    return (semi >= 0 ? contentType.substring(0, semi)
                            : contentType).trim();
                }
                return null;
        }
    }

    public static int fixBinFiles(Context ctx, String folder) {
        int fixed = 0;
        if (Build.VERSION.SDK_INT < 29) return 0;
        String rel = Environment.DIRECTORY_DOWNLOADS
                + "/MuseLEHA/" + folder + "/";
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
                try (InputStream in = ctx.getContentResolver()
                        .openInputStream(uri)) {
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

    private static File seenFile(Context ctx, int slot) {
        return new File(ctx.getFilesDir(),
                "dlseen-" + Store.suffix(slot) + ".json");
    }

    public static synchronized boolean markSeenIfNew(Context ctx, int slot,
            String url) {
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
