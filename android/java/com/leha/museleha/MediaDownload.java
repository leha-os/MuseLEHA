package com.leha.museleha;

import android.content.Context;
import android.webkit.CookieManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Media download queue (1.9.15): unlimited background queue,
 * 3 parallel, pause/resume/cancel/retry, Range resume for direct
 * files, HLS/DASH segment download (unencrypted only — encrypted
 * HLS / DRM DASH are refused and labelled, never bypassed),
 * silent shade notification (existing one-tap standard), image
 * batch, audio-only when the source offers it, and channel
 * batch with dedupe/throttle/stop-on-429-or-login-wall.
 * Runs in the account process so cookies are that account's.
 */
public final class MediaDownload {
    private MediaDownload() {}

    private static final int PARALLEL = 3;
    // Lazy pool: created on first enqueue only, threads time out
    // after 60s idle so a disabled/idle downloader runs nothing.
    private static volatile ExecutorService pool;

    private static ExecutorService pool() {
        ExecutorService p = pool;
        if (p == null) {
            synchronized (MediaDownload.class) {
                if (pool == null) {
                    java.util.concurrent.ThreadPoolExecutor tpe =
                            new java.util.concurrent
                                    .ThreadPoolExecutor(PARALLEL,
                                    PARALLEL, 60,
                                    java.util.concurrent.TimeUnit.SECONDS,
                                    new java.util.concurrent
                                            .LinkedBlockingQueue<>());
                    tpe.allowCoreThreadTimeOut(true);
                    pool = tpe;
                }
                p = pool;
            }
        }
        return p;
    }
    private static final List<MediaSniff.QueueItem> QUEUE =
            new ArrayList<>();
    private static final Map<String, Task> TASKS =
            new ConcurrentHashMap<>();
    private static final AtomicInteger SEQ = new AtomicInteger();

    private static final class Task {
        MediaSniff.QueueItem item;
        int slot;
        String userAgent = "";
        String referer = "";
        String registryId = "";
        volatile boolean pauseWanted;
        volatile boolean cancelWanted;
        int notifyId;
        File tmp;
        int segmentIndex; // HLS/DASH resume point (in-memory)
    }

    public static synchronized List<MediaSniff.QueueItem> queue() {
        return new ArrayList<>(QUEUE);
    }

    /** Queue incl. items restored after process death (RUNNING
     *  becomes PAUSED; resume continues with Range/.part). */
    public static List<MediaSniff.QueueItem> queue(Context ctx) {
        ensureLoaded(ctx.getApplicationContext());
        return queue();
    }

    private static volatile boolean loaded;

    private static synchronized void ensureLoaded(Context app) {
        if (loaded) return;
        loaded = true;
        try {
            File f = new File(app.getFilesDir(), "media-queue.json");
            if (!f.isFile()) return;
            String text = new String(java.nio.file.Files
                    .readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            org.json.JSONArray arr = new org.json.JSONArray(text);
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String url = o.optString("url", "");
                if (url.isEmpty() || MediaSniff.isYoutubeUrl(url)) {
                    continue;
                }
                MediaSniff.QueueItem item = new MediaSniff.QueueItem();
                item.id = o.optString("id", "md" + i);
                item.url = url;
                item.name = o.optString("name", "media");
                item.folder = o.optString("folder", "");
                item.doneBytes = o.optLong("done", 0);
                item.totalBytes = o.optLong("total", -1);
                item.retries = o.optInt("retries", 0);
                String st = o.optString("state", "PAUSED");
                try {
                    item.state = MediaSniff.State.valueOf(st);
                } catch (Exception e) {
                    item.state = MediaSniff.State.PAUSED;
                }
                if (item.state == MediaSniff.State.RUNNING) {
                    item.state = MediaSniff.State.PAUSED;
                }
                Task task = new Task();
                task.item = item;
                task.slot = o.optInt("slot", 1);
                task.userAgent = o.optString("ua", "");
                task.referer = o.optString("referer", "");
                task.registryId = o.optString("registryId", "");
                task.notifyId = Downloader.nextNotifyId(task.slot);
                QUEUE.add(item);
                TASKS.put(item.id, task);
            }
        } catch (Exception ignored) {}
        // Restored QUEUED items continue in background.
        boolean anyQueued = false;
        for (MediaSniff.QueueItem q : QUEUE) {
            if (q.state == MediaSniff.State.QUEUED) anyQueued = true;
        }
        if (anyQueued) pump(app);
    }

    private static void persist(Context app) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            synchronized (MediaDownload.class) {
                for (MediaSniff.QueueItem q : QUEUE) {
                    if (q.state == MediaSniff.State.DONE
                            || q.state == MediaSniff.State.CANCELLED) {
                        continue;
                    }
                    Task t = TASKS.get(q.id);
                    org.json.JSONObject o = new org.json.JSONObject();
                    o.put("id", q.id);
                    o.put("url", q.url);
                    o.put("name", q.name);
                    o.put("folder", q.folder);
                    o.put("state", q.state.name());
                    o.put("done", q.doneBytes);
                    o.put("total", q.totalBytes);
                    o.put("retries", q.retries);
                    o.put("slot", t == null ? 1 : t.slot);
                    o.put("ua", t == null ? "" : t.userAgent);
                    o.put("referer", t == null ? "" : t.referer);
                    o.put("registryId",
                            t == null ? "" : t.registryId);
                    arr.put(o);
                }
            }
            java.nio.file.Files.write(new File(app.getFilesDir(),
                    "media-queue.json").toPath(),
                    arr.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    public static String enqueue(Context ctx, int slot, String url,
            String name, String folder, String userAgent,
            String referer, String registryId) {
        if (url == null || !(url.startsWith("http://")
                || url.startsWith("https://"))) return null;
        ensureLoaded(ctx.getApplicationContext());
        // YouTube downloading is noted only in 1.9.15 — refused.
        if (MediaSniff.isYoutubeUrl(url)
                || MediaSniff.isYoutubeUrl(referer)) return null;
        MediaSniff.QueueItem item = new MediaSniff.QueueItem();
        item.id = "md" + System.currentTimeMillis() + "-"
                + SEQ.incrementAndGet();
        item.url = url;
        item.name = name == null || name.isEmpty()
                ? Downloader.fileNameFromUrl(url, "media") : name;
        item.folder = folder == null ? "" : folder;
        item.state = MediaSniff.State.QUEUED;
        Task task = new Task();
        task.item = item;
        task.slot = slot;
        task.userAgent = userAgent == null ? "" : userAgent;
        task.referer = referer == null ? "" : referer;
        task.registryId = registryId == null ? "" : registryId;
        task.notifyId = Downloader.nextNotifyId(slot);
        synchronized (MediaDownload.class) {
            QUEUE.add(item);
            // Cap history: drop oldest finished beyond 200.
            while (QUEUE.size() > 200) {
                MediaSniff.QueueItem first = QUEUE.get(0);
                if (first.state == MediaSniff.State.DONE
                        || first.state == MediaSniff.State.ERROR
                        || first.state == MediaSniff.State.CANCELLED) {
                    QUEUE.remove(0);
                } else break;
            }
        }
        TASKS.put(item.id, task);
        persist(ctx.getApplicationContext());
        // Shade notification at enqueue time (silent, one-tap std).
        Notify.showProgress(ctx.getApplicationContext(), task.notifyId,
                slot, "Đang tải media", item.name, 0, -1);
        pump(ctx.getApplicationContext());
        return item.id;
    }

    private static void pump(Context app) {
        List<MediaSniff.QueueItem> next;
        synchronized (MediaDownload.class) {
            next = MediaSniff.nextRunnable(QUEUE, PARALLEL);
            for (MediaSniff.QueueItem q : next) {
                q.state = MediaSniff.State.RUNNING;
                q.startedAtMs = System.currentTimeMillis();
            }
        }
        for (MediaSniff.QueueItem q : next) {
            Task task = TASKS.get(q.id);
            if (task != null) pool().execute(() -> run(app, task));
        }
    }

    public static boolean pause(String id) {
        Task t = TASKS.get(id);
        if (t == null || !t.item.canPause()) return false;
        t.pauseWanted = true;
        return true;
    }

    public static boolean resume(Context ctx, String id) {
        Task t = TASKS.get(id);
        if (t == null || !t.item.canResume()) return false;
        t.pauseWanted = false;
        t.cancelWanted = false;
        t.item.state = MediaSniff.State.QUEUED;
        t.item.error = "";
        pump(ctx.getApplicationContext());
        return true;
    }

    public static boolean cancel(String id) {
        Task t = TASKS.get(id);
        if (t == null || !t.item.canCancel()) return false;
        t.cancelWanted = true;
        if (t.item.state == MediaSniff.State.QUEUED
                || t.item.state == MediaSniff.State.PAUSED) {
            t.item.state = MediaSniff.State.CANCELLED;
            if (t.tmp != null) t.tmp.delete();
        }
        return true;
    }

    public static boolean retry(Context ctx, String id) {
        Task t = TASKS.get(id);
        if (t == null || !t.item.canRetry()) return false;
        t.item.retries++;
        t.pauseWanted = false;
        t.cancelWanted = false;
        t.item.state = MediaSniff.State.QUEUED;
        t.item.error = "";
        pump(ctx.getApplicationContext());
        return true;
    }

    private static HttpURLConnection open(String url, Task task,
                                          String range) throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setInstanceFollowRedirects(true);
        if (!task.userAgent.isEmpty()) {
            c.setRequestProperty("User-Agent", task.userAgent);
        }
        if (!task.referer.isEmpty()) {
            c.setRequestProperty("Referer", task.referer);
        }
        try {
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null && !cookie.isEmpty()) {
                c.setRequestProperty("Cookie", cookie);
            }
        } catch (Exception ignored) {}
        if (range != null) c.setRequestProperty("Range", range);
        return c;
    }

    private static String fetchText(String url, Task task,
                                    int[] statusOut) throws Exception {
        HttpURLConnection c = open(url, task, null);
        int status = c.getResponseCode();
        if (statusOut != null) statusOut[0] = status;
        if (status >= 400) {
            throw new Exception("HTTP " + status);
        }
        try (InputStream in = c.getInputStream()) {
            java.io.ByteArrayOutputStream bos =
                    new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            int r;
            while ((r = in.read(buf)) >= 0) {
                if (r == 0) continue;
                bos.write(buf, 0, r);
                if (bos.size() > 4 * 1024 * 1024) {
                    throw new Exception("Danh sách phát quá lớn");
                }
            }
            return new String(bos.toByteArray(),
                    StandardCharsets.UTF_8);
        }
    }

    private static void run(Context app, Task task) {
        MediaSniff.QueueItem item = task.item;
        try {
            File dir = new File(app.getCacheDir(), "media-queue");
            dir.mkdirs();
            if (task.tmp == null) {
                task.tmp = new File(dir, item.id + ".part");
            }
            MediaSniff.Kind kind = MediaSniff.classify(item.url, null);
            if (kind == MediaSniff.Kind.HLS) {
                downloadHls(app, task);
            } else if (kind == MediaSniff.Kind.DASH) {
                downloadDash(app, task);
            } else {
                downloadDirect(app, task, item.url);
            }
            if (task.cancelWanted) {
                item.state = MediaSniff.State.CANCELLED;
                task.tmp.delete();
                return;
            }
            if (task.pauseWanted) {
                item.state = MediaSniff.State.PAUSED;
                Notify.showProgress(app, task.notifyId, task.slot,
                        "Đã tạm dừng tải media", item.name,
                        item.doneBytes, item.totalBytes);
                return;
            }
            item.state = MediaSniff.State.DONE;
            if (!task.registryId.isEmpty()) {
                Store.markMediaDownloaded(app, task.registryId);
            }
            String mime = kind == MediaSniff.Kind.AUDIO ? "audio/*"
                    : kind == MediaSniff.Kind.IMAGE ? "image/*"
                    : "video/*";
            String name = item.name;
            if (kind == MediaSniff.Kind.HLS
                    && !name.toLowerCase().endsWith(".ts")
                    && !name.toLowerCase().endsWith(".mp4")) {
                name = name + ".ts";
            }
            Downloader.saveTempFileTo(app, task.slot, task.tmp, name,
                    mime, null, task.notifyId, item.folder);
        } catch (Exception e) {
            if (task.cancelWanted) {
                item.state = MediaSniff.State.CANCELLED;
            } else {
                item.state = MediaSniff.State.ERROR;
                item.error = e.getMessage() == null
                        ? e.toString() : e.getMessage();
                Notify.showDownloadError(app, task.notifyId, task.slot,
                        "Tải media thất bại", item.name + " — "
                                + item.error, null, null);
            }
        } finally {
            item.updatedAtMs = System.currentTimeMillis();
            persist(app);
            pump(app);
        }
    }

    private static void progress(Context app, Task task) {
        MediaSniff.QueueItem item = task.item;
        long now = System.currentTimeMillis();
        if (now - item.updatedAtMs < 700) return;
        item.updatedAtMs = now;
        String extra = MediaSniff.humanSpeed(item.speedBps(now));
        String eta = MediaSniff.humanEta(item.etaSeconds(now));
        Notify.showProgress(app, task.notifyId, task.slot,
                "Đang tải media"
                        + (extra.isEmpty() ? "" : " · " + extra)
                        + (eta.isEmpty() ? "" : " · còn " + eta),
                item.name, item.doneBytes, item.totalBytes);
    }

    /** Direct file with Range resume from the .part file. */
    private static void downloadDirect(Context app, Task task,
                                       String url) throws Exception {
        MediaSniff.QueueItem item = task.item;
        long have = task.tmp.exists() ? task.tmp.length() : 0;
        HttpURLConnection c = open(url, task,
                have > 0 ? "bytes=" + have + "-" : null);
        int status = c.getResponseCode();
        String stop = MediaSniff.stopReason(status, "");
        if (!stop.isEmpty()) throw new Exception(stop);
        if (status >= 400) throw new Exception("HTTP " + status);
        boolean append = have > 0 && status == 206;
        if (!append) have = 0;
        long len = c.getContentLengthLong();
        item.totalBytes = len > 0 ? have + len : -1;
        item.doneBytes = have;
        try (InputStream in = c.getInputStream();
             FileOutputStream out = new FileOutputStream(task.tmp, append)) {
            byte[] buf = new byte[128 * 1024];
            int r;
            while ((r = in.read(buf)) >= 0) {
                if (task.cancelWanted || task.pauseWanted) return;
                if (r == 0) continue;
                out.write(buf, 0, r);
                item.doneBytes += r;
                progress(app, task);
            }
        }
    }

    private static void downloadSegments(Context app, Task task,
            List<String> segments, String initSegment)
            throws Exception {
        MediaSniff.QueueItem item = task.item;
        List<String> all = new ArrayList<>();
        if (initSegment != null && !initSegment.isEmpty()) {
            all.add(initSegment);
        }
        all.addAll(segments);
        if (all.isEmpty()) throw new Exception("Không có đoạn media");
        boolean append = task.segmentIndex > 0 && task.tmp.exists();
        if (!append) {
            task.segmentIndex = 0;
            item.doneBytes = 0;
        }
        item.totalBytes = -1;
        try (FileOutputStream out =
                     new FileOutputStream(task.tmp, append)) {
            for (int i = task.segmentIndex; i < all.size(); i++) {
                if (task.cancelWanted || task.pauseWanted) {
                    task.segmentIndex = i;
                    return;
                }
                HttpURLConnection c = open(all.get(i), task, null);
                int status = c.getResponseCode();
                String stop = MediaSniff.stopReason(status, "");
                if (!stop.isEmpty()) throw new Exception(stop);
                if (status >= 400) {
                    throw new Exception("HTTP " + status
                            + " ở đoạn " + (i + 1) + "/" + all.size());
                }
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[128 * 1024];
                    int r;
                    while ((r = in.read(buf)) >= 0) {
                        if (r > 0) {
                            out.write(buf, 0, r);
                            item.doneBytes += r;
                        }
                    }
                }
                task.segmentIndex = i + 1;
                // Segment-count progress in the shade text.
                item.updatedAtMs = 0;
                Notify.showProgress(app, task.notifyId, task.slot,
                        "Đang tải media · đoạn " + (i + 1) + "/"
                                + all.size(),
                        item.name, item.doneBytes, -1);
            }
        }
    }

    private static void downloadHls(Context app, Task task)
            throws Exception {
        String text = fetchText(task.item.url, task, null);
        MediaSniff.HlsPlaylist p = MediaSniff.parseHls(text,
                task.item.url);
        if (p.encrypted) {
            throw new Exception("HLS có mã hoá (EXT-X-KEY) — "
                    + "không tải để tránh phá DRM.");
        }
        if (p.master) {
            MediaSniff.Item best = MediaSniff.pickHighest(p.variants);
            if (best == null) throw new Exception("Không có luồng HLS");
            String variantText = fetchText(best.url, task, null);
            MediaSniff.HlsPlaylist media = MediaSniff.parseHls(
                    variantText, best.url);
            if (media.encrypted) {
                throw new Exception("HLS có mã hoá (EXT-X-KEY) — "
                        + "không tải để tránh phá DRM.");
            }
            if (media.live) {
                throw new Exception("Luồng trực tiếp (live) — "
                        + "chỉ tải video đã kết thúc (VOD).");
            }
            downloadSegments(app, task, media.segments,
                    media.initSegment);
        } else {
            if (p.live) {
                throw new Exception("Luồng trực tiếp (live) — "
                        + "chỉ tải video đã kết thúc (VOD).");
            }
            downloadSegments(app, task, p.segments, p.initSegment);
        }
    }

    private static void downloadDash(Context app, Task task)
            throws Exception {
        String text = fetchText(task.item.url, task, null);
        MediaSniff.DashManifest d = MediaSniff.parseDash(text,
                task.item.url);
        if (d.drm) {
            throw new Exception("DASH có DRM (ContentProtection) — "
                    + "không tải để tránh phá DRM.");
        }
        MediaSniff.Item best = MediaSniff.pickHighest(
                d.representations);
        if (best == null) throw new Exception("Không có luồng DASH");
        List<String> segs = null;
        for (Map.Entry<String, List<String>> e : d.segments.entrySet()) {
            if (e.getKey().startsWith(best.url + "|")) segs = e.getValue();
        }
        if (segs == null || segs.isEmpty()) {
            downloadDirect(app, task, best.url);
            return;
        }
        downloadSegments(app, task, segs, "");
    }

    // ---------- channel batch ----------

    public interface BatchListener {
        void onProgress(String message);
        void onDone(String message);
    }

    private static volatile boolean batchCancel;

    public static void cancelBatch() { batchCancel = true; }

    /**
     * Queue a whole public channel/profile: resolve each selected
     * item's public page (throttled), stop on 429/login wall,
     * skip already-downloaded, enqueue at max quality into a
     * per-channel folder. Background thread; listener on caller.
     */
    public static void runChannelBatch(Context ctx, int slot,
            List<MediaSniff.ChannelItem> selected, String folder,
            String userAgent, BatchListener listener) {
        batchCancel = false;
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            int queued = 0, skipped = 0;
            java.util.Set<String> done =
                    Store.downloadedMediaIds(app);
            List<MediaSniff.ChannelItem> todo =
                    MediaSniff.skipDownloaded(selected, done);
            skipped = selected.size() - todo.size();
            for (int i = 0; i < todo.size(); i++) {
                if (batchCancel) {
                    listener.onDone("Đã dừng hàng loạt · đã xếp "
                            + queued + " video");
                    return;
                }
                MediaSniff.ChannelItem ci = todo.get(i);
                try {
                    if (i > 0) {
                        Thread.sleep(MediaSniff.throttleMs(i));
                    }
                    Task probe = new Task();
                    probe.slot = slot;
                    probe.userAgent = userAgent == null ? "" : userAgent;
                    int[] status = new int[1];
                    String html;
                    try {
                        html = fetchText(ci.url, probe, status);
                    } catch (Exception e) {
                        String stop = MediaSniff.stopReason(
                                status[0], e.getMessage());
                        if (!stop.isEmpty()) {
                            listener.onDone(stop + " Đã xếp "
                                    + queued + " video trước đó.");
                            return;
                        }
                        continue;
                    }
                    String stop = MediaSniff.stopReason(status[0], html);
                    if (!stop.isEmpty()) {
                        listener.onDone(stop + " Đã xếp " + queued
                                + " video trước đó.");
                        return;
                    }
                    List<MediaSniff.Item> streams =
                            streamsFromHtml(html, ci.url);
                    MediaSniff.Item best =
                            MediaSniff.pickHighest(streams);
                    if (best == null) continue;
                    String name = (ci.title == null
                            || ci.title.isEmpty()
                            ? ci.id.replace(':', '_') : ci.title)
                            + extensionFor(best);
                    enqueue(app, slot, best.url, name, folder,
                            userAgent, ci.url, ci.id);
                    queued++;
                    listener.onProgress("Đã xếp " + queued + "/"
                            + todo.size() + " video"
                            + (skipped > 0 ? " · bỏ qua " + skipped
                                    + " đã tải" : ""));
                } catch (InterruptedException e) {
                    return;
                } catch (Exception ignored) {
                    // One bad item never kills the batch.
                }
            }
            listener.onDone("Xong hàng loạt · đã xếp " + queued
                    + " video" + (skipped > 0
                            ? " · bỏ qua " + skipped + " đã tải" : "")
                    + " · thư mục " + folder);
        }, "museleha-channel-batch").start();
    }

    private static String extensionFor(MediaSniff.Item it) {
        switch (it.kind) {
            case HLS: return ".ts";
            case AUDIO: return ".m4a";
            case IMAGE: return ".jpg";
            default: return ".mp4";
        }
    }

    /** Stream URLs a public page itself exposes (no deciphering,
     *  no login/DRM circumvention). */
    public static List<MediaSniff.Item> streamsFromHtml(String html,
                                                        String pageUrl) {
        List<MediaSniff.Item> out = new ArrayList<>();
        if (html == null || MediaSniff.isYoutubeUrl(pageUrl)) {
            return out;
        }
        String text = html.replace("\\u002F", "/").replace("\\/", "/");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "\"(?:playAddr|downloadAddr|url)\"\\s*:\\s*\""
                        + "(https:[^\"]+?)\"").matcher(text);
        int n = 0;
        while (m.find() && n < 40) {
            n++;
            String url = m.group(1);
            if (MediaSniff.isYoutubeUrl(url)) continue;
            MediaSniff.Kind kind = MediaSniff.classify(url, null);
            if (kind == MediaSniff.Kind.OTHER) continue;
            MediaSniff.Item it = new MediaSniff.Item();
            it.url = url;
            it.kind = kind;
            it.audioOnly = kind == MediaSniff.Kind.AUDIO;
            it.watermarked = url.toLowerCase().contains("watermark");
            it.pageUrl = pageUrl == null ? "" : pageUrl;
            out.add(it);
        }
        return MediaSniff.dedupe(out, 40);
    }
}
