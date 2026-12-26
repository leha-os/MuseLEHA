package com.leha.museleha;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pro media downloader logic (1.9.15), pure + JVM testable.
 * Passive sniffing classification, HLS (m3u8) master/media
 * playlist parsing, DASH (MPD) representation parsing, quality
 * picking (highest available = "nét căng"), audio-only picking,
 * public-page media extraction helpers (only streams the page
 * itself offers), TikTok/channel/profile
 * batch collection + selection + dedupe + throttle/stop policy,
 * and download-queue state (pause/resume/cancel/retry, speed/ETA).
 *
 * Hard rules: no DRM bypass (ContentProtection / encrypted HLS
 * keys are refused and labelled), no paywall/login-wall bypass,
 * no watermark removal — a watermarked stream is downloaded
 * exactly as offered and labelled as such. YouTube downloading
 * is NOT in this build (noted only, per Ha 27/12/2026): YouTube
 * page/stream URLs are refused here so the general sniffer can
 * never become a YouTube downloader.
 * Desktop mirrors this in media.js.
 */
public final class MediaSniff {
    private MediaSniff() {}

    public enum Kind { VIDEO, AUDIO, IMAGE, HLS, DASH, OTHER }

    public static Kind classify(String url, String mime) {
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        String path = u;
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        int hash = path.indexOf('#');
        if (hash >= 0) path = path.substring(0, hash);
        if (path.endsWith(".m3u8") || m.contains("mpegurl")) return Kind.HLS;
        if (path.endsWith(".mpd") || m.contains("dash+xml")) return Kind.DASH;
        if (m.startsWith("video/") || endsWithAny(path,
                ".mp4", ".webm", ".mov", ".mkv", ".m4v", ".ts")) {
            return Kind.VIDEO;
        }
        if (m.startsWith("audio/") || endsWithAny(path,
                ".mp3", ".m4a", ".aac", ".ogg", ".opus", ".wav", ".flac")) {
            return Kind.AUDIO;
        }
        if (m.startsWith("image/") || endsWithAny(path,
                ".png", ".jpg", ".jpeg", ".gif", ".webp", ".bmp",
                ".heic", ".avif")) {
            return Kind.IMAGE;
        }
        return Kind.OTHER;
    }

    private static boolean endsWithAny(String path, String... exts) {
        for (String e : exts) if (path.endsWith(e)) return true;
        return false;
    }

    /** YouTube page/stream hosts: downloading refused in 1.9.15. */
    public static boolean isYoutubeUrl(String url) {
        if (url == null) return false;
        String host = Sandbox.hostOf(url.toLowerCase(Locale.ROOT));
        return host.equals("youtube.com")
                || host.endsWith(".youtube.com")
                || host.equals("youtu.be")
                || host.endsWith(".youtu.be")
                || host.equals("googlevideo.com")
                || host.endsWith(".googlevideo.com")
                || host.equals("youtube-nocookie.com")
                || host.endsWith(".youtube-nocookie.com");
    }

    public static boolean isMedia(String url, String mime) {
        return classify(url, mime) != Kind.OTHER;
    }

    public static final class Item {
        public String url = "";
        public Kind kind = Kind.OTHER;
        public String label = "";
        public int width, height;
        public long bandwidth;
        public boolean audioOnly;
        public boolean watermarked;
        public String pageUrl = "";

        public String qualityLabel() {
            if (height > 0) return height + "p";
            if (width > 0) return width + "px";
            if (bandwidth > 0) {
                return Math.round(bandwidth / 1000.0) + " kbps";
            }
            return audioOnly ? "Âm thanh" : "Mặc định";
        }
        /** Sort key: pixels first, then bandwidth. */
        long score() {
            long px = (long) Math.max(width, 0) * Math.max(height, 0);
            return px * 1000 + bandwidth / 1000;
        }
    }

    /** Highest quality first; audio-only items last unless asked. */
    public static List<Item> sortByQuality(List<Item> items) {
        List<Item> out = new ArrayList<>(items == null
                ? new ArrayList<>() : items);
        out.sort((a, b) -> Long.compare(b.score(), a.score()));
        return out;
    }

    /** "Nét căng": highest available video (or overall) item. */
    public static Item pickHighest(List<Item> items) {
        Item best = null;
        for (Item it : sortByQuality(items)) {
            if (it.audioOnly) continue;
            best = it;
            break;
        }
        if (best == null && items != null && !items.isEmpty()) {
            best = sortByQuality(items).get(0);
        }
        return best;
    }

    /** Audio-only mode: only when the source offers an audio
     *  stream; never fabricate one by stripping video. */
    public static Item pickAudioOnly(List<Item> items) {
        Item best = null;
        if (items != null) {
            for (Item it : items) {
                if (!it.audioOnly && it.kind != Kind.AUDIO) continue;
                if (best == null || it.bandwidth > best.bandwidth) {
                    best = it;
                }
            }
        }
        return best;
    }

    /** Dedupe by URL, keep first, cap the sniff list (perf). */
    public static List<Item> dedupe(List<Item> items, int cap) {
        Map<String, Item> seen = new LinkedHashMap<>();
        if (items != null) {
            for (Item it : items) {
                if (it == null || it.url == null || it.url.isEmpty()) {
                    continue;
                }
                seen.putIfAbsent(it.url, it);
                if (seen.size() >= cap) break;
            }
        }
        return new ArrayList<>(seen.values());
    }

    // ---------- HLS ----------

    public static final class HlsPlaylist {
        public boolean master;
        public boolean encrypted; // EXT-X-KEY METHOD != NONE
        public final List<Item> variants = new ArrayList<>();
        public final List<String> segments = new ArrayList<>();
        public String initSegment = ""; // EXT-X-MAP
        public boolean live; // no EXT-X-ENDLIST
    }

    static String resolve(String base, String rel) {
        if (rel == null) return "";
        String r = rel.trim();
        if (r.startsWith("http://") || r.startsWith("https://")) return r;
        if (base == null || base.isEmpty()) return r;
        try {
            return new java.net.URL(new java.net.URL(base), r).toString();
        } catch (Exception e) {
            return r;
        }
    }

    private static String attr(String line, String name) {
        Matcher m = Pattern.compile(name + "=(?:\"([^\"]*)\"|([^,]+))")
                .matcher(line);
        if (!m.find()) return "";
        return m.group(1) != null ? m.group(1) : m.group(2).trim();
    }

    public static HlsPlaylist parseHls(String text, String baseUrl) {
        HlsPlaylist p = new HlsPlaylist();
        if (text == null) return p;
        String[] lines = text.split("\n");
        Item pending = null;
        boolean endList = false;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                p.master = true;
                pending = new Item();
                pending.kind = Kind.HLS;
                String bw = attr(line, "BANDWIDTH");
                try { pending.bandwidth = Long.parseLong(bw); }
                catch (Exception ignored) {}
                String res = attr(line, "RESOLUTION");
                String[] wh = res.toLowerCase(Locale.ROOT).split("x");
                if (wh.length == 2) {
                    try {
                        pending.width = Integer.parseInt(wh[0]);
                        pending.height = Integer.parseInt(wh[1]);
                    } catch (Exception ignored) {}
                }
                String codecs = attr(line, "CODECS").toLowerCase(Locale.ROOT);
                pending.audioOnly = !codecs.isEmpty()
                        && !codecs.contains("avc") && !codecs.contains("hev")
                        && !codecs.contains("vp9") && !codecs.contains("av01");
                pending.label = pending.qualityLabel();
            } else if (line.startsWith("#EXT-X-MEDIA")) {
                String type = attr(line, "TYPE");
                if ("AUDIO".equalsIgnoreCase(type)) {
                    Item a = new Item();
                    a.kind = Kind.HLS;
                    a.audioOnly = true;
                    a.url = resolve(baseUrl, attr(line, "URI"));
                    a.label = "Âm thanh " + attr(line, "NAME");
                    if (!a.url.isEmpty()) p.variants.add(a);
                }
            } else if (line.startsWith("#EXT-X-KEY")) {
                String method = attr(line, "METHOD");
                if (!method.isEmpty()
                        && !"NONE".equalsIgnoreCase(method)) {
                    p.encrypted = true;
                }
            } else if (line.startsWith("#EXT-X-MAP")) {
                p.initSegment = resolve(baseUrl, attr(line, "URI"));
            } else if (line.startsWith("#EXT-X-ENDLIST")) {
                endList = true;
            } else if (!line.startsWith("#")) {
                String url = resolve(baseUrl, line);
                if (pending != null) {
                    pending.url = url;
                    p.variants.add(pending);
                    pending = null;
                } else {
                    p.segments.add(url);
                }
            }
        }
        p.live = !p.master && !endList && !p.segments.isEmpty();
        return p;
    }

    // ---------- DASH ----------

    public static final class DashManifest {
        public boolean drm; // ContentProtection present
        public final List<Item> representations = new ArrayList<>();
        /** representation url -> segment urls (init first) */
        public final Map<String, List<String>> segments =
                new LinkedHashMap<>();
    }

    private static String xmlAttr(String tag, String name) {
        Matcher m = Pattern.compile(name + "\\s*=\\s*\"([^\"]*)\"")
                .matcher(tag);
        return m.find() ? m.group(1) : "";
    }

    private static int intAttr(String tag, String name) {
        try { return Integer.parseInt(xmlAttr(tag, name)); }
        catch (Exception e) { return 0; }
    }

    /** Parse an MPD: representations + SegmentTemplate/List/BaseURL
     *  segments. DRM (ContentProtection) is flagged, never bypassed. */
    public static DashManifest parseDash(String text, String baseUrl) {
        DashManifest d = new DashManifest();
        if (text == null) return d;
        d.drm = text.contains("ContentProtection");
        String base = baseUrl;
        Matcher bm = Pattern.compile("<BaseURL>([^<]+)</BaseURL>")
                .matcher(text);
        if (bm.find()) base = resolve(baseUrl, bm.group(1).trim());
        // AdaptationSet blocks carry mimeType; Representation inside.
        Matcher sets = Pattern.compile(
                "<AdaptationSet([^>]*)>(.*?)</AdaptationSet>",
                Pattern.DOTALL).matcher(text);
        boolean anySet = false;
        while (sets.find()) {
            anySet = true;
            parseDashSet(d, sets.group(1), sets.group(2), base);
        }
        if (!anySet) parseDashSet(d, "", text, base);
        return d;
    }

    /** Expand $Number%05d$ style DASH template variables. */
    static String expandNumber(String tpl, int number) {
        Matcher m = Pattern.compile("\\$Number%0(\\d+)d\\$")
                .matcher(tpl);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            int width = Integer.parseInt(m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement(
                    String.format(Locale.ROOT, "%0" + width + "d",
                            number)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static void parseDashSet(DashManifest d, String setAttrs,
                                     String body, String base) {
        String setMime = xmlAttr(setAttrs, "mimeType");
        String setType = xmlAttr(setAttrs, "contentType");
        // SegmentTemplate at set level (may be overridden per rep).
        String tplInit = "", tplMedia = "";
        int tplStart = 1;
        Matcher tm = Pattern.compile("<SegmentTemplate([^>]*)/?>")
                .matcher(body);
        if (tm.find()) {
            tplInit = xmlAttr(tm.group(1), "initialization");
            tplMedia = xmlAttr(tm.group(1), "media");
            tplStart = Math.max(1, intAttr(tm.group(1), "startNumber"));
            if (tplStart == 0) tplStart = 1;
        }
        int segCount = 0;
        Matcher tl = Pattern.compile("<S\\s[^>]*?r=\"(\\d+)\"")
                .matcher(body);
        int repeats = 0;
        while (tl.find()) repeats += Integer.parseInt(tl.group(1));
        Matcher sCount = Pattern.compile("<S[\\s/>]").matcher(body);
        while (sCount.find()) segCount++;
        segCount += repeats;
        List<String> listSegs = new ArrayList<>();
        Matcher sl = Pattern.compile("<SegmentURL[^>]*media=\"([^\"]+)\"")
                .matcher(body);
        while (sl.find()) listSegs.add(resolve(base, sl.group(1)));

        Matcher reps = Pattern.compile(
                "<Representation([^>]*)>(.*?)</Representation>"
                        + "|<Representation([^>]*)/>",
                Pattern.DOTALL).matcher(body);
        while (reps.find()) {
            String attrs = reps.group(1) != null
                    ? reps.group(1) : reps.group(3);
            String inner = reps.group(2) == null ? "" : reps.group(2);
            Item it = new Item();
            it.kind = Kind.DASH;
            String mime = xmlAttr(attrs, "mimeType");
            if (mime.isEmpty()) mime = setMime;
            it.audioOnly = mime.startsWith("audio")
                    || "audio".equalsIgnoreCase(setType);
            it.width = intAttr(attrs, "width");
            it.height = intAttr(attrs, "height");
            try {
                it.bandwidth = Long.parseLong(xmlAttr(attrs, "bandwidth"));
            } catch (Exception ignored) {}
            String id = xmlAttr(attrs, "id");
            it.label = it.qualityLabel();
            String repBase = base;
            Matcher rb = Pattern.compile("<BaseURL>([^<]+)</BaseURL>")
                    .matcher(inner);
            List<String> segs = new ArrayList<>();
            if (rb.find()) {
                repBase = resolve(base, rb.group(1).trim());
                segs.add(repBase);
                it.url = repBase;
            } else if (!listSegs.isEmpty()) {
                segs.addAll(listSegs);
                it.url = listSegs.get(0);
            } else if (!tplMedia.isEmpty()) {
                if (!tplInit.isEmpty()) {
                    segs.add(resolve(base, tplInit
                            .replace("$RepresentationID$", id)
                            .replace("$Bandwidth$",
                                    String.valueOf(it.bandwidth))));
                }
                int n = Math.max(segCount, 1);
                for (int i = 0; i < n; i++) {
                    segs.add(resolve(base, expandNumber(tplMedia,
                                    tplStart + i)
                            .replace("$RepresentationID$", id)
                            .replace("$Bandwidth$",
                                    String.valueOf(it.bandwidth))
                            .replace("$Number$",
                                    String.valueOf(tplStart + i))));
                }
                it.url = segs.isEmpty() ? "" : segs.get(0);
            }
            if (it.url.isEmpty()) it.url = repBase;
            d.representations.add(it);
            d.segments.put(it.url + "|" + id, segs);
        }
    }

    // ---------- public page extraction ----------

    /**
     * Script run ONLY when the user opens "Tải media" on a page:
     * collects <video>/<audio>/<img> sources, og:video, and stream
     * URLs the public page itself exposes (TikTok/other public
     * page JSON: only plain "url" fields already in the page —
     * no signature deciphering, no login/DRM circumvention).
     * Returns a JSON array string.
     */
    public static String extractionScript() {
        return "(function(){try{var out=[],seen={};"
+ "function add(url,kind,label,wm){if(!url||seen[url])return;"
+ "if(!/^https?:/.test(url))return;seen[url]=1;"
+ "out.push({url:url,kind:kind,label:label||'',watermarked:!!wm});}"
+ "document.querySelectorAll('video').forEach(function(v){"
+ "add(v.currentSrc||v.src,'video',document.title);"
+ "v.querySelectorAll('source').forEach(function(s){"
+ "add(s.src,'video',document.title);});});"
+ "document.querySelectorAll('audio').forEach(function(a){"
+ "add(a.currentSrc||a.src,'audio',document.title);});"
+ "document.querySelectorAll('img').forEach(function(i){"
+ "var u=i.currentSrc||i.src;"
+ "if(u&&(i.naturalWidth>=200||/\\.(png|jpe?g|webp)/i.test(u)))"
+ "add(u,'image',i.alt||'');});"
+ "var og=document.querySelector('meta[property=\"og:video\"]');"
+ "if(og)add(og.content,'video',document.title);"
+ "var ogi=document.querySelector('meta[property=\"og:image\"]');"
+ "if(ogi)add(ogi.content,'image',document.title);"
+ "var html=document.documentElement.innerHTML;"
+ "var re=/\"(?:playAddr|downloadAddr|url)\"\\s*:\\s*\"(https:[^\"]+?)\"/g,m;"
+ "var n=0;while((m=re.exec(html))&&n<40){n++;"
+ "var u=m[1].replace(/\\\\u002F/g,'/').replace(/\\\\\\//g,'/');"
+ "if(/\\.(mp4|m3u8|mpd|mp3|m4a)(\\?|$)/i.test(u))"
+ "add(u,/m3u8/i.test(u)?'hls':/mpd/i.test(u)?'dash':"
+ "/mp3|m4a/i.test(u)?'audio':'video',document.title,"
+ "/watermark/i.test(u));}"
+ "return JSON.stringify(out.slice(0,80));"
+ "}catch(e){return '[]';}})()";
    }

    /** Watermark label: offered stream kept as-is, labelled. */
    public static String watermarkLabel(Item it) {
        return it != null && it.watermarked
                ? " · có watermark (giữ nguyên như nguồn)" : "";
    }

    // ---------- channel / profile batch ----------

    public static final class ChannelItem {
        public String id = "";
        public String url = "";
        public String title = "";
    }

    private static final Pattern TT_ID = Pattern.compile(
            "/video/(\\d{10,25})");

    /**
     * Collect public video links from a channel/profile page's
     * HTML/JSON text (links the page itself renders). Deduped,
     * order preserved. No login-wall scraping: caller stops when
     * the page demands login (see stopReason).
     */
    public static List<ChannelItem> collectChannelItems(String html,
            String pageUrl) {
        Map<String, ChannelItem> out = new LinkedHashMap<>();
        if (html == null || isYoutubeUrl(pageUrl)) {
            return new ArrayList<>(); // YouTube: noted only
        }
        String text = html.replace("\\u002F", "/").replace("\\/", "/");
        Matcher tm = Pattern.compile(
                "(https://www\\.tiktok\\.com/@[A-Za-z0-9._-]+/video/\\d+)")
                .matcher(text);
        while (tm.find()) {
            String url = tm.group(1);
            Matcher idm = TT_ID.matcher(url);
            String id = idm.find() ? idm.group(1) : url;
            ChannelItem ci = new ChannelItem();
            ci.id = "tt:" + id;
            ci.url = url;
            out.putIfAbsent(ci.id, ci);
        }
        // Generic: same-host video links on other public pages.
        if (out.isEmpty() && pageUrl != null && !isYoutubeUrl(pageUrl)) {
            Matcher gm = Pattern.compile(
                    "href=\"([^\"]*(?:/video/|/watch)[^\"]*)\"")
                    .matcher(text);
            while (gm.find()) {
                String url = resolve(pageUrl, gm.group(1));
                ChannelItem ci = new ChannelItem();
                ci.id = url;
                ci.url = url;
                out.putIfAbsent(ci.id, ci);
            }
        }
        return new ArrayList<>(out.values());
    }

    /** Selection: all / 1-based inclusive range / first N. */
    public static List<ChannelItem> select(List<ChannelItem> items,
            int from1, int to1, int count) {
        List<ChannelItem> all = items == null
                ? new ArrayList<>() : items;
        int from = Math.max(1, from1);
        int to = to1 <= 0 ? all.size() : Math.min(to1, all.size());
        List<ChannelItem> out = new ArrayList<>();
        for (int i = from; i <= to && i <= all.size(); i++) {
            out.add(all.get(i - 1));
            if (count > 0 && out.size() >= count) break;
        }
        return out;
    }

    /** Skip already-downloaded ids (dedupe registry). */
    public static List<ChannelItem> skipDownloaded(
            List<ChannelItem> items, Set<String> downloadedIds) {
        List<ChannelItem> out = new ArrayList<>();
        if (items != null) {
            for (ChannelItem ci : items) {
                if (downloadedIds == null
                        || !downloadedIds.contains(ci.id)) out.add(ci);
            }
        }
        return out;
    }

    /** Throttle between channel items: polite, bounded. */
    public static long throttleMs(int index) {
        return 1500L + (index % 5) * 250L;
    }

    /** Stop conditions: 429 / login wall / paywall. Returns a
     *  Vietnamese reason or "" to continue. */
    public static String stopReason(int httpStatus, String bodyHint) {
        if (httpStatus == 429) {
            return "Máy chủ giới hạn tốc độ (429) — đã dừng hàng loạt "
                    + "để tránh bị chặn. Thử lại sau.";
        }
        if (httpStatus == 401 || httpStatus == 403) {
            return "Trang yêu cầu đăng nhập/quyền (" + httpStatus
                    + ") — chỉ tải nội dung công khai, đã dừng.";
        }
        String b = bodyHint == null ? ""
                : bodyHint.toLowerCase(Locale.ROOT);
        if (b.contains("sign in to confirm") || b.contains("loginwall")
                || b.contains("log in to continue")
                || b.contains("đăng nhập để tiếp tục")) {
            return "Gặp tường đăng nhập — chỉ tải nội dung công khai, "
                    + "đã dừng.";
        }
        return "";
    }

    /** Folder name per channel (filesystem-safe). */
    public static String channelFolder(String channelName,
                                       String pageUrl) {
        String name = channelName == null ? "" : channelName.trim();
        if (name.isEmpty() && pageUrl != null) {
            Matcher m = Pattern.compile("@([A-Za-z0-9._-]+)")
                    .matcher(pageUrl);
            if (m.find()) name = m.group(1);
            else name = Sandbox.hostOf(pageUrl);
        }
        name = name.replaceAll("[\\\\/:*?\"<>|]", " ")
                .replaceAll("\\s+", " ").trim();
        if (name.length() > 60) name = name.substring(0, 60).trim();
        return name.isEmpty() ? "Kenh" : name;
    }

    // ---------- download queue state ----------

    public enum State { QUEUED, RUNNING, PAUSED, DONE, ERROR, CANCELLED }

    public static final class QueueItem {
        public String id = "";
        public String url = "";
        public String name = "";
        public String folder = "";
        public State state = State.QUEUED;
        public long doneBytes, totalBytes = -1;
        public long startedAtMs, updatedAtMs;
        public int retries;
        public String error = "";

        public int percent() {
            if (totalBytes <= 0) return -1;
            return (int) Math.min(100, doneBytes * 100 / totalBytes);
        }
        /** Bytes/sec over the running window; 0 when unknown. */
        public long speedBps(long nowMs) {
            long dt = nowMs - startedAtMs;
            if (dt <= 0 || doneBytes <= 0) return 0;
            return doneBytes * 1000 / dt;
        }
        /** ETA seconds; -1 unknown. */
        public long etaSeconds(long nowMs) {
            long speed = speedBps(nowMs);
            if (speed <= 0 || totalBytes <= 0) return -1;
            long left = Math.max(0, totalBytes - doneBytes);
            return left / speed;
        }
        public boolean canPause() { return state == State.RUNNING; }
        public boolean canResume() {
            return state == State.PAUSED || state == State.ERROR;
        }
        public boolean canCancel() {
            return state == State.QUEUED || state == State.RUNNING
                    || state == State.PAUSED;
        }
        public boolean canRetry() {
            return state == State.ERROR || state == State.CANCELLED;
        }
    }

    /** Unlimited queue: every item is kept; at most {@code parallel}
     *  run at once, the rest wait QUEUED (background). */
    public static List<QueueItem> nextRunnable(
            List<QueueItem> queue, int parallel) {
        int running = 0;
        List<QueueItem> out = new ArrayList<>();
        if (queue == null) return out;
        for (QueueItem q : queue) {
            if (q.state == State.RUNNING) running++;
        }
        for (QueueItem q : queue) {
            if (running + out.size() >= Math.max(1, parallel)) break;
            if (q.state == State.QUEUED) out.add(q);
        }
        return out;
    }

    public static String humanSpeed(long bps) {
        if (bps <= 0) return "";
        if (bps < 1024) return bps + " B/s";
        if (bps < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.0f KB/s", bps / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1f MB/s", bps / 1048576.0);
    }

    public static String humanEta(long seconds) {
        if (seconds < 0) return "";
        if (seconds < 60) return seconds + " giây";
        if (seconds < 3600) return (seconds / 60) + " phút";
        return (seconds / 3600) + " giờ " + ((seconds % 3600) / 60)
                + " phút";
    }

    /** Downloaded-id registry encode/decode (one id per line). */
    public static Set<String> parseRegistry(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (text != null) {
            for (String line : text.split("\n")) {
                String s = line.trim();
                if (!s.isEmpty()) out.add(s);
            }
        }
        return out;
    }

    public static String encodeRegistry(Set<String> ids) {
        return ids == null ? "" : String.join("\n", ids);
    }
}
