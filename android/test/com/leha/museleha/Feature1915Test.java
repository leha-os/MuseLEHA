package com.leha.museleha;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/** 1.9.15 pure logic: adblock, PIN, WireGuard, media, editor,
 *  backup crypto, tab pin/group/incognito, perf budgets.
 *  YouTube downloading is noted only: refused everywhere. */
public final class Feature1915Test {
    private static int checks = 0;

    private static void ok(boolean cond, String label) {
        checks++;
        if (!cond) throw new AssertionError(label);
    }

    public static void main(String[] args) throws Exception {
        adBlock();
        pinLock();
        wireGuard();
        media();
        editorAndPerf();
        crypto();
        tabs();
        System.out.println("Feature1915Test: " + checks + " checks OK");
    }

    private static void adBlock() {
        AdBlock.Rules r = AdBlock.parse(
                "! comment\n"
                + "||ads.example.com^\n"
                + "||tracker.example.net/pixel\n"
                + "@@||ads.example.com/allowed.js\n"
                + "@@||good.example.org^\n"
                + "||good.example.org^\n"
                + "##.ad-banner\n"
                + "news.vn##.popup-ad\n"
                + "bad line with spaces\n"
                + "example.com#@#.not-ad\n");
        ok(r.networkCount() == 3, "adblock network count");
        ok(r.cosmeticCount() == 2, "adblock cosmetic count");
        ok(r.skipped >= 1, "adblock skipped counted");
        AdBlock.Matcher m = new AdBlock.Matcher(r,
                AdBlock.parseAllowlist("allowed.vn"));
        ok(m.shouldBlock("https://ads.example.com/x.js",
                "https://news.vn/a", false), "block host");
        ok(m.shouldBlock("https://sub.ads.example.com/x.js",
                "https://news.vn/a", false), "block subdomain");
        ok(!m.shouldBlock("https://ads.example.com/allowed.js",
                "https://news.vn/a", false), "@@ path exception wins");
        ok(!m.shouldBlock("https://good.example.org/x.js",
                "https://news.vn/a", false), "@@ host exception wins");
        ok(m.shouldBlock("https://tracker.example.net/pixel.gif",
                "https://news.vn/a", false), "block path rule");
        ok(!m.shouldBlock("https://tracker.example.net/other.gif",
                "https://news.vn/a", false), "path rule scoped");
        // First-party exempt + main-frame + protected + allowlist.
        ok(!m.shouldBlock("https://ads.example.com/x.js",
                "https://www.example.com/a", false),
                "first-party exempt");
        ok(!m.shouldBlock("https://ads.example.com/x.js",
                "https://news.vn/a", true), "main frame never");
        ok(!m.shouldBlock("https://accounts.google.com/x.js",
                "https://news.vn/a", false), "protected auth host");
        ok(!m.shouldBlock("https://ads.example.com/x.js",
                "https://allowed.vn/a", false), "allowlist page");
        ok(m.blocked == 3, "blocked counter");
        String css = m.cosmeticCss("news.vn");
        ok(css.contains(".ad-banner") && css.contains(".popup-ad"),
                "cosmetic generic+domain");
        ok(m.cosmeticCss("allowed.vn").isEmpty(),
                "cosmetic allowlist off");
        ok(m.cosmeticScript("news.vn").contains("museleha-adblock-css"),
                "cosmetic script idempotent id");
        ok(AdBlock.validUpdateUrl("https://example.com/list.txt"),
                "update url https ok");
        ok(!AdBlock.validUpdateUrl("http://example.com/list.txt"),
                "update url http refused");
        ok(!AdBlock.validUpdateUrl("https://user:pw@example.com/x"),
                "update url credentials refused");
        AdBlock.Matcher bundled = AdBlock.bundledMatcher(null);
        ok(bundled.rules.networkCount() > 40, "bundled rules present");
        ok(bundled.shouldBlock("https://doubleclick.net/x",
                "https://news.vn/", false), "bundled blocks");
        ok(!bundled.shouldBlock(
                "https://connect.facebook.net/en_US/fbevents.js",
                "https://news.vn/", false), "bundled @@ exception");
    }

    private static void pinLock() {
        ok(PinLock.validPin("1234"), "pin 4 ok");
        ok(!PinLock.validPin("123"), "pin short refused");
        ok(!PinLock.validPin("12a4"), "pin letters refused");
        String rec = PinLock.createRecord("246810");
        ok(rec.startsWith("v1$120000$"), "pin record format");
        ok(!rec.contains("246810"), "pin never stored plain");
        ok(PinLock.verify(rec, "246810"), "pin verify ok");
        ok(!PinLock.verify(rec, "246811"), "pin verify wrong");
        ok(!PinLock.verify("garbage", "246810"), "pin malformed");
        ok(!PinLock.createRecord("246810").equals(rec),
                "pin salt random");
        ok(PinLock.lockoutSeconds(4) == 0, "lockout none <5");
        ok(PinLock.lockoutSeconds(5) == 30, "lockout 30s");
        ok(PinLock.lockoutSeconds(10) == 60, "lockout 60s");
        ok(PinLock.lockoutSeconds(15) == 300, "lockout 300s");
        ok(PinLock.lockoutRemainingMs(1000, 400) == 600,
                "lockout remaining");
    }

    private static String key32(int seed) {
        byte[] b = new byte[32];
        Arrays.fill(b, (byte) seed);
        return Base64.getEncoder().encodeToString(b);
    }

    private static void wireGuard() {
        String conf = "[Interface]\nPrivateKey = " + key32(1)
                + "\nAddress = 10.0.0.2/32\nDNS = 1.1.1.1, home.lan\n"
                + "MTU = 1280\n[Peer]\nPublicKey = " + key32(2)
                + "\nAllowedIPs = 0.0.0.0/0, ::/0\n"
                + "Endpoint = vpn.example.com:51820\n"
                + "PersistentKeepalive = 25\n";
        WireGuard.Result r = WireGuard.parse(conf);
        ok(r.ok, "wg parse ok: " + r.error);
        ok(WireGuard.isFullTunnel(r.config), "wg full tunnel");
        ok(!r.config.summary().contains(key32(1)),
                "wg summary hides private key");
        ok(WireGuard.redact(conf).contains("đã ẩn")
                && !WireGuard.redact(conf).contains(key32(1)),
                "wg redact");
        ok(WireGuard.NOT_CONNECTED_LABEL.contains("Chưa kết nối"),
                "wg honest not-connected label");
        ok(!WireGuard.parse(conf.replace(key32(1), "short")).ok,
                "wg bad private key refused");
        ok(!WireGuard.parse(conf.replace("10.0.0.2/32",
                "999.0.0.2/32")).ok, "wg bad address refused");
        ok(!WireGuard.parse(conf.replace("vpn.example.com:51820",
                "vpn.example.com:99999")).ok,
                "wg bad endpoint port refused");
        ok(!WireGuard.parse("").ok, "wg empty refused");
        ok(WireGuard.validEndpoint("[2001:db8::1]:51820"),
                "wg ipv6 endpoint");
        ok(!WireGuard.validIp("2001:::1"), "wg bad ipv6 refused");
    }

    private static MediaSniff.Item item(String url, int h, long bw,
                                        boolean audio) {
        MediaSniff.Item it = new MediaSniff.Item();
        it.url = url;
        it.height = h;
        it.width = h * 16 / 9;
        it.bandwidth = bw;
        it.audioOnly = audio;
        it.kind = MediaSniff.classify(url, null);
        return it;
    }

    private static void media() {
        ok(MediaSniff.classify("https://x.vn/a.m3u8?t=1", null)
                == MediaSniff.Kind.HLS, "classify hls");
        ok(MediaSniff.classify("https://x.vn/a.mpd", null)
                == MediaSniff.Kind.DASH, "classify dash");
        ok(MediaSniff.classify("https://x.vn/a.mp4", null)
                == MediaSniff.Kind.VIDEO, "classify mp4");
        // YouTube refused (noted only).
        ok(MediaSniff.isYoutubeUrl("https://www.youtube.com/watch?v=x"),
                "youtube host detected");
        ok(MediaSniff.isYoutubeUrl("https://rr1---sn.googlevideo.com/v"),
                "googlevideo detected");
        ok(!MediaSniff.isYoutubeUrl("https://www.tiktok.com/@a"),
                "tiktok not youtube");
        ok(MediaSniff.collectChannelItems(
                "watch?v=abcdefghijk /shorts/abcdefghijk",
                "https://www.youtube.com/@chan").isEmpty(),
                "youtube channel batch refused");

        List<MediaSniff.Item> items = Arrays.asList(
                item("https://x.vn/720.mp4", 720, 2000000, false),
                item("https://x.vn/1080.mp4", 1080, 5000000, false),
                item("https://x.vn/audio.m4a", 0, 128000, true));
        ok(MediaSniff.pickHighest(items).height == 1080,
                "pick highest nét căng");
        ok(MediaSniff.pickAudioOnly(items).url.endsWith("audio.m4a"),
                "pick audio only");
        ok(MediaSniff.dedupe(Arrays.asList(items.get(0),
                items.get(0)), 80).size() == 1, "dedupe");

        String master = "#EXTM3U\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=800000,"
                + "RESOLUTION=640x360,CODECS=\"avc1.4d401f,mp4a.40.2\"\n"
                + "360.m3u8\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=5000000,"
                + "RESOLUTION=1920x1080,CODECS=\"avc1.640028,mp4a.40.2\"\n"
                + "1080.m3u8\n"
                + "#EXT-X-MEDIA:TYPE=AUDIO,NAME=\"vi\",URI=\"audio.m3u8\"\n";
        MediaSniff.HlsPlaylist h = MediaSniff.parseHls(master,
                "https://x.vn/master.m3u8");
        ok(h.master && h.variants.size() == 3, "hls master variants");
        ok(MediaSniff.pickHighest(h.variants).height == 1080,
                "hls pick 1080");
        ok(MediaSniff.pickAudioOnly(h.variants) != null,
                "hls audio rendition");
        MediaSniff.HlsPlaylist enc = MediaSniff.parseHls(
                "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k\"\n"
                + "#EXTINF:4,\nseg1.ts\n#EXT-X-ENDLIST\n",
                "https://x.vn/v.m3u8");
        ok(enc.encrypted, "hls encrypted flagged (DRM refuse)");
        MediaSniff.HlsPlaylist vod = MediaSniff.parseHls(
                "#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n"
                + "#EXTINF:4,\nseg1.ts\n#EXT-X-ENDLIST\n",
                "https://x.vn/v.m3u8");
        ok(!vod.live && vod.segments.size() == 1
                && vod.initSegment.endsWith("init.mp4"), "hls vod");

        String mpd = "<MPD><Period>"
                + "<AdaptationSet mimeType=\"video/mp4\">"
                + "<SegmentTemplate initialization=\"init-$RepresentationID$.mp4\""
                + " media=\"seg-$RepresentationID$-$Number%05d$.m4s\""
                + " startNumber=\"1\">"
                + "<SegmentTimeline><S t=\"0\" d=\"4\" r=\"2\"/>"
                + "</SegmentTimeline></SegmentTemplate>"
                + "<Representation id=\"v1080\" width=\"1920\""
                + " height=\"1080\" bandwidth=\"5000000\"/>"
                + "<Representation id=\"v360\" width=\"640\""
                + " height=\"360\" bandwidth=\"800000\"/>"
                + "</AdaptationSet>"
                + "<AdaptationSet mimeType=\"audio/mp4\">"
                + "<Representation id=\"a1\" bandwidth=\"128000\">"
                + "<BaseURL>audio.mp4</BaseURL></Representation>"
                + "</AdaptationSet></Period></MPD>";
        MediaSniff.DashManifest d = MediaSniff.parseDash(mpd,
                "https://x.vn/manifest.mpd");
        ok(!d.drm && d.representations.size() == 3, "dash reps");
        ok(MediaSniff.pickHighest(d.representations).height == 1080,
                "dash pick 1080");
        boolean segOk = false;
        for (List<String> segs : d.segments.values()) {
            if (segs.toString().contains("seg-v1080-00001.m4s")
                    && segs.toString().contains("seg-v1080-00003.m4s")) {
                segOk = true;
            }
        }
        ok(segOk, "dash $Number%05d$ segments");
        ok(MediaSniff.parseDash(
                "<MPD><ContentProtection/></MPD>",
                "https://x.vn/m.mpd").drm, "dash DRM flagged");

        // TikTok channel batch: collect/dedupe/select/skip/throttle.
        String html = "https://www.tiktok.com/@kenh/video/7300000000000000001 "
                + "https://www.tiktok.com/@kenh/video/7300000000000000001 "
                + "https://www.tiktok.com/@kenh/video/7300000000000000002 "
                + "https://www.tiktok.com/@kenh/video/7300000000000000003";
        List<MediaSniff.ChannelItem> all =
                MediaSniff.collectChannelItems(html,
                        "https://www.tiktok.com/@kenh");
        ok(all.size() == 3, "tiktok collect dedupe");
        ok(MediaSniff.select(all, 2, 3, 0).size() == 2,
                "channel select range");
        ok(MediaSniff.select(all, 1, 0, 2).size() == 2,
                "channel select count");
        java.util.Set<String> done = MediaSniff.parseRegistry(
                all.get(0).id);
        ok(MediaSniff.skipDownloaded(all, done).size() == 2,
                "channel skip downloaded");
        ok(MediaSniff.throttleMs(0) >= 1000, "channel throttle");
        ok(!MediaSniff.stopReason(429, "").isEmpty(), "stop 429");
        ok(!MediaSniff.stopReason(200, "log in to continue")
                .isEmpty(), "stop login wall");
        ok(MediaSniff.stopReason(200, "ok").isEmpty(), "continue ok");
        ok("kenh".equals(MediaSniff.channelFolder("",
                "https://www.tiktok.com/@kenh")), "channel folder");

        // Queue state/speed/ETA/parallel.
        List<MediaSniff.QueueItem> q = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            MediaSniff.QueueItem qi = new MediaSniff.QueueItem();
            qi.id = "q" + i;
            qi.state = i == 0 ? MediaSniff.State.RUNNING
                    : MediaSniff.State.QUEUED;
            q.add(qi);
        }
        ok(MediaSniff.nextRunnable(q, 3).size() == 2,
                "queue parallel cap, unlimited waiting");
        MediaSniff.QueueItem run = q.get(0);
        run.doneBytes = 500;
        run.totalBytes = 1000;
        run.startedAtMs = 0;
        ok(run.percent() == 50, "queue percent");
        ok(run.speedBps(1000) == 500, "queue speed");
        ok(run.etaSeconds(1000) == 1, "queue eta");
        ok(run.canPause() && !run.canResume(), "queue transitions");
        String extract = MediaSniff.extractionScript();
        ok(extract.getBytes(StandardCharsets.UTF_8).length
                <= Perf.MEDIA_EXTRACT_BUDGET, "extract script budget");
    }

    private static void editorAndPerf() {
        String script = PageEditor.script();
        ok(PageEditor.scriptBytes() <= PageEditor.SCRIPT_BUDGET_BYTES,
                "editor script budget");
        ok(!script.contains("fetch(")
                && !script.contains("XMLHttpRequest")
                && !script.contains("sendBeacon"),
                "editor local-only, no network");
        ok(script.contains("chỉ trên máy bạn"), "editor label in page");
        ok(PageEditor.command("add-text", "a'b").contains("a\\'b"),
                "editor command escaped");
        ok(!Perf.shouldBuildAdBlock(false)
                && Perf.shouldBuildAdBlock(true),
                "perf disabled = no adblock build");
        ok(!Perf.shouldInjectEditor(false)
                && Perf.shouldInjectEditor(true),
                "perf editor only on open");
        ok(Perf.shouldSniffMedia("https://x.vn/a.mp4")
                && !Perf.shouldSniffMedia("https://x.vn/page.html"),
                "perf sniff cheap classify");
    }

    private static void crypto() throws Exception {
        byte[] plain = "session-data-{\"cookie\":\"x\"}"
                .getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream enc = new ByteArrayOutputStream();
        Crypto.encrypt(new ByteArrayInputStream(plain), enc,
                "mat-khau-dung".toCharArray());
        ok(Crypto.hasMagic(enc.toByteArray()), "backup magic");
        ByteArrayOutputStream dec = new ByteArrayOutputStream();
        Crypto.decrypt(new ByteArrayInputStream(enc.toByteArray()),
                dec, "mat-khau-dung".toCharArray());
        ok(Arrays.equals(plain, dec.toByteArray()),
                "backup round-trip");
        boolean threw = false;
        try {
            Crypto.decrypt(new ByteArrayInputStream(
                    enc.toByteArray()), new ByteArrayOutputStream(),
                    "sai-mat-khau".toCharArray());
        } catch (Exception e) {
            threw = true;
        }
        ok(threw, "backup wrong password fails clean");
    }

    private static void tabs() {
        TabState.State s = TabState.sanitize(null, "",
                TabState.HOME_URL);
        TabState.Result a = TabState.add(s, "https://a.vn/");
        ok(a.ok, "tab add");
        s = a.state;
        String firstId = s.tabs.get(0).id;
        TabState.Result pin = TabState.setPinned(s, a.tab.id, true);
        ok(pin.ok && pin.state.tabs.get(0).id.equals(a.tab.id),
                "pinned tab first");
        ok(!TabState.close(pin.state, a.tab.id).ok,
                "pinned tab cannot close");
        TabState.Result grp = TabState.setGroup(pin.state, firstId,
                "  Việc   A ");
        ok(grp.ok && TabState.groups(grp.state)
                .contains("Việc A"), "tab group label");
        TabState.Result inc = TabState.addIncognito(grp.state,
                "https://secret.vn/");
        ok(inc.ok && inc.tab.incognito, "incognito tab");
        boolean leaked = false;
        for (TabState.Tab t : TabState.persistable(inc.state)) {
            if (t.incognito) leaked = true;
        }
        ok(!leaked, "incognito never persisted");
    }
}
