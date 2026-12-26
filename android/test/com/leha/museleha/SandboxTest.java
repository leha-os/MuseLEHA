package com.leha.museleha;

/** JVM tests for per-account sandbox pure logic (1.9.12). */
public final class SandboxTest {
    private static int pass, fail;

    private static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        String def = "Mozilla/5.0 (Linux; Android 14) Chrome/131 Mobile";

        // UA presets + desktop site
        check("default restores original",
                def.equals(Sandbox.resolveUa(Sandbox.UA_DEFAULT, false, def)));
        check("desktop upgrades default",
                Sandbox.resolveUa(Sandbox.UA_DEFAULT, true, def)
                        .contains("Windows NT"));
        check("desktop upgrades chrome android",
                Sandbox.resolveUa(Sandbox.UA_CHROME_ANDROID, true, def)
                        .contains("Windows NT"));
        check("firefox kept with desktop",
                Sandbox.resolveUa(Sandbox.UA_FIREFOX_PC, true, def)
                        .contains("Firefox"));
        check("safari mac",
                Sandbox.presetUa(Sandbox.UA_SAFARI_MAC).contains("Macintosh"));
        check("bad preset normalizes",
                Sandbox.normalizeUaPreset(99) == Sandbox.UA_DEFAULT);
        check("desktop identity firefox",
                Sandbox.isDesktopIdentity(Sandbox.UA_FIREFOX_PC, false));
        check("mobile identity chrome android",
                !Sandbox.isDesktopIdentity(Sandbox.UA_CHROME_ANDROID, false));

        // userAgentData consistency
        check("default identity script empty",
                Sandbox.identityScript(Sandbox.UA_DEFAULT, false, def)
                        .isEmpty());
        check("firefox deletes userAgentData",
                Sandbox.identityScript(Sandbox.UA_FIREFOX_PC, false,
                        Sandbox.presetUa(Sandbox.UA_FIREFOX_PC))
                        .contains("delete Navigator.prototype.userAgentData"));
        check("safari deletes userAgentData",
                Sandbox.identityScript(Sandbox.UA_SAFARI_MAC, false,
                        Sandbox.presetUa(Sandbox.UA_SAFARI_MAC))
                        .contains("delete Navigator.prototype.userAgentData"));
        String chromePc = Sandbox.identityScript(Sandbox.UA_CHROME_PC,
                false, Sandbox.presetUa(Sandbox.UA_CHROME_PC));
        check("chrome pc fakes userAgentData desktop",
                chromePc.contains("userAgentData")
                        && chromePc.contains("mobile:false")
                        && chromePc.contains("Windows"));
        String chromeAndroid = Sandbox.identityScript(
                Sandbox.UA_CHROME_ANDROID, false,
                Sandbox.presetUa(Sandbox.UA_CHROME_ANDROID));
        check("chrome android mobile hints",
                chromeAndroid.contains("mobile:true")
                        && chromeAndroid.contains("Pixel 8"));

        // Proxy validation
        check("disabled empty proxy valid",
                Sandbox.validateProxy(false, "http", "", 0, "", "") == null);
        check("enabled needs host",
                Sandbox.validateProxy(true, "http", "", 8080, "", "")
                        != null);
        check("enabled needs port",
                Sandbox.validateProxy(true, "http", "proxy.example.com",
                        0, "", "") != null);
        check("valid socks5 with auth",
                Sandbox.validateProxy(true, "socks5", "proxy.example.com",
                        1080, "user", "pass") == null);
        check("host with scheme rejected",
                !Sandbox.isValidProxyHost("http://proxy.example.com"));
        check("host with port rejected",
                !Sandbox.isValidProxyHost("proxy.example.com:8080"));
        check("ipv4 host ok", Sandbox.isValidProxyHost("203.0.113.7"));
        check("password without user rejected",
                Sandbox.validateProxy(false, "http", "proxy.example.com",
                        8080, "", "pass") != null);
        check("parse port ok", Sandbox.parsePort("8080") == 8080);
        check("parse port too big", Sandbox.parsePort("70000") == 0);
        check("parse port text", Sandbox.parsePort("abc") == 0);
        check("proxy type normalize",
                "socks5".equals(Sandbox.normalizeProxyType("SOCKS")));
        Sandbox.Config cfg = new Sandbox.Config();
        cfg.proxyEnabled = true;
        cfg.proxyType = "socks5";
        cfg.proxyHost = "Proxy.Example.com";
        cfg.proxyPort = 1080;
        cfg.proxyUser = "user";
        cfg.proxyPassword = "secret";
        check("proxy rule no credentials",
                "socks5://proxy.example.com:1080"
                        .equals(Sandbox.proxyRule(cfg)));
        check("proxy summary hides password",
                !Sandbox.proxySummary(cfg).contains("secret"));

        // Privacy
        check("dnt headers off",
                Sandbox.doNotTrackHeaders(false).length == 0);
        check("dnt headers on",
                Sandbox.doNotTrackHeaders(true).length == 2);
        check("tz valid", Sandbox.isValidTimezone("Asia/Ho_Chi_Minh"));
        check("tz empty is off", Sandbox.isValidTimezone(""));
        check("tz bogus rejected", !Sandbox.isValidTimezone("Mars/Olympus"));
        check("tz injection rejected",
                !Sandbox.isValidTimezone("Asia/Ho_Chi_Minh';alert(1)"));
        check("tz script mentions zone",
                Sandbox.timezoneScript("Asia/Tokyo").contains("Asia/Tokyo"));
        check("tz script empty when off",
                Sandbox.timezoneScript("").isEmpty());

        // Ad/tracker blocker
        check("doubleclick blocked",
                Sandbox.isBlockedUrl(
                        "https://googleads.g.doubleclick.net/pagead/id",
                        false));
        check("ga blocked",
                Sandbox.isBlockedUrl(
                        "https://www.google-analytics.com/analytics.js",
                        false));
        check("facebook connect blocked",
                Sandbox.isBlockedUrl(
                        "https://connect.facebook.net/en_US/fbevents.js",
                        false));
        check("facebook pixel blocked",
                Sandbox.isBlockedUrl(
                        "https://www.facebook.com/tr?id=1&ev=PageView",
                        false));
        check("facebook main not blocked",
                !Sandbox.isBlockedUrl("https://www.facebook.com/login",
                        false));
        check("clarity blocked",
                Sandbox.isBlockedUrl("https://www.clarity.ms/tag/abc",
                        false));
        check("muse never blocked",
                !Sandbox.isBlockedUrl("https://muse.ai/api/x", false));
        check("anthropic never blocked",
                !Sandbox.isBlockedUrl("https://api.anthropic.com/v1/x",
                        false));
        check("main frame never blocked",
                !Sandbox.isBlockedUrl("https://doubleclick.net/", true));
        check("lookalike host not blocked",
                !Sandbox.isBlockedUrl("https://notdoubleclick.net/x",
                        false));
        check("non-http not blocked",
                !Sandbox.isBlockedUrl("blob:https://doubleclick.net/x",
                        false));
        check("hostOf strips port/userinfo",
                "example.com".equals(
                        Sandbox.hostOf("https://u:p@example.com:8443/a")));

        // Page tools
        check("translate url",
                Sandbox.translateUrl("https://example.com/a b")
                        .startsWith("https://translate.google.com/translate")
                        && Sandbox.translateUrl("https://example.com/a b")
                                .contains("tl=vi"));
        check("translate rejects non-http",
                Sandbox.translateUrl("about:blank") == null);
        check("reader uses textContent",
                Sandbox.readerScript().contains("textContent"));
        check("dark on/off",
                Sandbox.darkPagesScript(true).contains("invert(1)")
                        && Sandbox.darkPagesScript(false)
                                .contains("remove"));
        check("unlock copy flag",
                Sandbox.unlockCopyScript(true)
                        .contains("__muselehaUnlock=true")
                        && Sandbox.unlockCopyScript(false)
                                .contains("__muselehaUnlock=false"));

        // Config defaults preserve old behaviour; key changes
        Sandbox.Config fresh = new Sandbox.Config();
        check("defaults off",
                fresh.uaPreset == Sandbox.UA_DEFAULT && !fresh.desktopSite
                        && !fresh.proxyEnabled
                        && !fresh.blockThirdPartyCookies && !fresh.adBlock
                        && !fresh.darkPages && !fresh.noImages
                        && !fresh.unlockCopy && fresh.timezoneId.isEmpty());
        String k1 = fresh.key();
        fresh.adBlock = true;
        check("key changes with config", !k1.equals(fresh.key()));

        // 1.9.13 proxy bypass + document-start script
        String[] bypass = Sandbox.proxyBypassRules();
        check("bypass localhost", bypass.length == 3
                && "localhost".equals(bypass[0])
                && "127.0.0.1".equals(bypass[1])
                && "::1".equals(bypass[2]));
        Sandbox.Config ds = new Sandbox.Config();
        check("document-start empty by default",
                Sandbox.documentStartScript(ds, def).isEmpty());
        ds.uaPreset = Sandbox.UA_FIREFOX_PC;
        ds.doNotTrack = true;
        ds.timezoneId = "Asia/Tokyo";
        String dsScript = Sandbox.documentStartScript(ds,
                Sandbox.presetUa(Sandbox.UA_FIREFOX_PC));
        check("document-start identity+dnt+tz",
                dsScript.contains("delete Navigator.prototype.userAgentData")
                        && dsScript.contains("globalPrivacyControl")
                        && dsScript.contains("Asia/Tokyo"));
        check("document-start null config",
                Sandbox.documentStartScript(null, def).isEmpty());

        System.out.println("SandboxTest " + pass + "/" + (pass + fail)
                + (fail == 0 ? " PASS" : " FAIL"));
        if (fail > 0) System.exit(1);
    }
}
