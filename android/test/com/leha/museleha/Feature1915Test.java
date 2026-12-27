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
        perfOnly();
        crypto();
        singlePage();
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

    private static void perfOnly() {
        ok(!Perf.shouldBuildAdBlock(false)
                && Perf.shouldBuildAdBlock(true),
                "perf disabled = no adblock build");
        ok(Perf.COSMETIC_CSS_BUDGET > 0, "cosmetic budget present");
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

    private static void singlePage() {
        java.util.List<TabState.Tab> saved = new ArrayList<>();
        saved.add(new TabState.Tab("a", "https://a.vn/", "A"));
        TabState.Tab inc = new TabState.Tab("b",
                "https://secret.vn/", "B");
        inc.incognito = true;
        saved.add(inc);
        TabState.State flat = TabState.sanitize(saved, "b",
                TabState.HOME_URL);
        ok(flat.tabs.size() == 1 && !flat.active().incognito,
                "one page, incognito flag cleared");
    }
}
