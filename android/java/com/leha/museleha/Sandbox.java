package com.leha.museleha;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * Per-account browser sandbox: pure logic (no Android imports, JVM
 * testable). One Config per account slot, stored in Store.Account;
 * accounts never share a Config, so identity/proxy/privacy choices
 * stay isolated per slot.
 *
 * Sandbox boundary on Android: each slot runs in its own process
 * (:accNN) with its own WebView data-directory suffix
 * (cookies/localStorage/IndexedDB fully separate). From 1.9.13
 * androidx.webkit 1.12.1 is vendored into the manual build
 * (android/vendor/, see PROVENANCE.md), so SandboxProxy applies
 * the per-account proxy for real via ProxyController
 * (PROXY_OVERRIDE): the override is process-wide, and because
 * each slot is its own process it is effectively per-account.
 * Devices whose WebView provider lacks PROXY_OVERRIDE still get
 * an honest "not supported on this device" status, never a fake
 * applied state. AndroidX multi-profile is not used; the
 * per-slot process + data directory remains the boundary.
 */
public final class Sandbox {
    private Sandbox() {}

    // ---------- config keys (accounts.json, per slot) ----------
    public static final String KEY_UA_PRESET = "sandboxUaPreset";
    public static final String KEY_DESKTOP_SITE = "desktopSite";
    public static final String KEY_PROXY_ENABLED = "proxyEnabled";
    public static final String KEY_PROXY_TYPE = "proxyType";
    public static final String KEY_PROXY_HOST = "proxyHost";
    public static final String KEY_PROXY_PORT = "proxyPort";
    public static final String KEY_PROXY_USER = "proxyUser";
    /** Password is stored only as AndroidKeyStore-encrypted text. */
    public static final String KEY_PROXY_PASSWORD_ENC = "proxyPasswordEnc";
    public static final String KEY_BLOCK_3P_COOKIES = "blockThirdPartyCookies";
    public static final String KEY_DO_NOT_TRACK = "doNotTrack";
    public static final String KEY_TIMEZONE = "sandboxTimezone";
    public static final String KEY_AD_BLOCK = "adBlock";
    public static final String KEY_AD_ALLOWLIST = "adBlockAllowlist";
    public static final String KEY_AD_UPDATE_URL = "adBlockUpdateUrl";
    public static final String KEY_DARK_PAGES = "darkPages";
    public static final String KEY_NO_IMAGES = "noImages";
    public static final String KEY_UNLOCK_COPY = "unlockCopy";

    /** Per-account sandbox settings. Defaults preserve pre-1.9.12
     *  behaviour exactly (default UA, third-party cookies allowed,
     *  no proxy, no blocking), so old accounts.json files load
     *  unchanged in effect. */
    public static final class Config {
        public int uaPreset = UA_DEFAULT;
        public boolean desktopSite = false;
        public boolean proxyEnabled = false;
        public String proxyType = "http";
        public String proxyHost = "";
        public int proxyPort = 0;
        public String proxyUser = "";
        public String proxyPassword = "";
        public boolean blockThirdPartyCookies = false;
        public boolean doNotTrack = false;
        public String timezoneId = "";
        public boolean adBlock = false;
        /** Page sites where adblock is off (comma separated). */
        public String adBlockAllowlist = "";
        /** Optional https EasyList-style list URL (user-chosen). */
        public String adBlockUpdateUrl = "";
        public boolean darkPages = false;
        public boolean noImages = false;
        public boolean unlockCopy = false;

        /** Change-detection key. Never log this: it fingerprints the
         *  proxy password (length + hash only, never the value). */
        public String key() {
            String pw = proxyPassword == null ? "" : proxyPassword;
            return uaPreset + "|" + desktopSite + "|" + proxyEnabled + "|"
                    + norm(proxyType) + "|" + norm(proxyHost) + "|" + proxyPort
                    + "|" + norm(proxyUser) + "|" + pw.length() + ":"
                    + pw.hashCode() + "|" + blockThirdPartyCookies + "|"
                    + doNotTrack + "|" + norm(timezoneId) + "|" + adBlock
                    + "|" + darkPages + "|" + noImages + "|" + unlockCopy;
        }
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim();
    }

    // ---------- browser identity (user-agent presets) ----------
    public static final int UA_DEFAULT = 0;
    public static final int UA_FIREFOX_PC = 1;
    public static final int UA_CHROME_PC = 2;
    public static final int UA_SAFARI_MAC = 3;
    public static final int UA_CHROME_ANDROID = 4;

    public static final String[] UA_LABELS = {
            "Mặc định", "Firefox PC", "Chrome PC", "Safari macOS",
            "Chrome Android"
    };

    private static final String UA_FIREFOX_PC_STR =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0)"
                    + " Gecko/20100101 Firefox/133.0";
    private static final String UA_CHROME_PC_STR =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"
                    + " AppleWebKit/537.36 (KHTML, like Gecko)"
                    + " Chrome/131.0.0.0 Safari/537.36";
    private static final String UA_SAFARI_MAC_STR =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)"
                    + " AppleWebKit/605.1.15 (KHTML, like Gecko)"
                    + " Version/17.4 Safari/605.1.15";
    private static final String UA_CHROME_ANDROID_STR =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8)"
                    + " AppleWebKit/537.36 (KHTML, like Gecko)"
                    + " Chrome/131.0.0.0 Mobile Safari/537.36";

    public static int normalizeUaPreset(int preset) {
        return (preset >= 0 && preset < UA_LABELS.length) ? preset : UA_DEFAULT;
    }

    public static String uaLabel(int preset) {
        return UA_LABELS[normalizeUaPreset(preset)];
    }

    /** Preset UA string, or null for Mặc định (caller restores the
     *  WebView's original UA). */
    public static String presetUa(int preset) {
        switch (normalizeUaPreset(preset)) {
            case UA_FIREFOX_PC: return UA_FIREFOX_PC_STR;
            case UA_CHROME_PC: return UA_CHROME_PC_STR;
            case UA_SAFARI_MAC: return UA_SAFARI_MAC_STR;
            case UA_CHROME_ANDROID: return UA_CHROME_ANDROID_STR;
            default: return null;
        }
    }

    /** True when the effective identity is a desktop browser. */
    public static boolean isDesktopIdentity(int preset, boolean desktopSite) {
        int p = normalizeUaPreset(preset);
        if (p == UA_FIREFOX_PC || p == UA_CHROME_PC || p == UA_SAFARI_MAC) {
            return true;
        }
        return desktopSite;
    }

    /**
     * Effective UA for this account's WebView only. Desktop-site with
     * the default or Chrome-Android identity upgrades to Chrome PC;
     * an explicit desktop preset already is desktop and is kept.
     * Returns defaultUa (the stripped original) for plain Mặc định.
     */
    public static String resolveUa(int preset, boolean desktopSite,
                                   String defaultUa) {
        int p = normalizeUaPreset(preset);
        if (desktopSite && (p == UA_DEFAULT || p == UA_CHROME_ANDROID)) {
            return UA_CHROME_PC_STR;
        }
        String ua = presetUa(p);
        return ua != null ? ua : defaultUa;
    }

    /**
     * JS that makes navigator identity consistent with the preset.
     * Chromium WebView exposes navigator.userAgentData (Client
     * Hints); leaving it untouched would contradict a Firefox /
     * Safari / desktop UA. Firefox and Safari have no userAgentData,
     * so it is deleted from Navigator.prototype there; Chrome
     * presets get a matching brands/mobile/platform object with
     * getHighEntropyValues. navigator.userAgent/platform/vendor are
     * aligned too. Returns "" for the plain default identity.
     * Since 1.9.13 this also runs at document start (see
     * documentStartScript) where the WebView provider supports
     * it; on devices without that support the onPageStarted
     * fallback may still lose the race against a page's earliest
     * inline script. The UA header itself is set natively and
     * always matches.
     */
    public static String identityScript(int preset, boolean desktopSite,
                                        String effectiveUa) {
        int p = normalizeUaPreset(preset);
        if (p == UA_DEFAULT && !desktopSite) return "";
        String ua = effectiveUa == null ? "" : effectiveUa;
        StringBuilder js = new StringBuilder();
        js.append("(function(){try{");
        js.append("var def=function(o,k,v){try{Object.defineProperty(o,k,")
                .append("{get:function(){return v;},configurable:true});")
                .append("}catch(e){}};");
        js.append("def(Navigator.prototype,'userAgent',")
                .append(jsString(ua)).append(");");
        if (p == UA_FIREFOX_PC || p == UA_SAFARI_MAC) {
            // No Client Hints in Firefox/Safari: remove, don't fake.
            js.append("try{delete Navigator.prototype.userAgentData;}")
                    .append("catch(e){}")
                    .append("if('userAgentData' in navigator){")
                    .append("def(Navigator.prototype,'userAgentData',")
                    .append("undefined);}");
            js.append("def(Navigator.prototype,'vendor',")
                    .append(jsString(p == UA_SAFARI_MAC
                            ? "Apple Computer, Inc." : ""))
                    .append(");");
            js.append("def(Navigator.prototype,'platform',")
                    .append(jsString(p == UA_SAFARI_MAC
                            ? "MacIntel" : "Win32"))
                    .append(");");
        } else {
            boolean mobile = p == UA_CHROME_ANDROID && !desktopSite;
            String platform = mobile ? "Android" : "Windows";
            String navPlatform = mobile ? "Linux armv8l" : "Win32";
            js.append("def(Navigator.prototype,'vendor','Google Inc.');");
            js.append("def(Navigator.prototype,'platform',")
                    .append(jsString(navPlatform)).append(");");
            js.append("var brands=[{brand:'Chromium',version:'131'},")
                    .append("{brand:'Google Chrome',version:'131'},")
                    .append("{brand:'Not_A Brand',version:'24'}];");
            js.append("var uad={brands:brands,mobile:")
                    .append(mobile ? "true" : "false")
                    .append(",platform:").append(jsString(platform))
                    .append(",getHighEntropyValues:function(hints){")
                    .append("return Promise.resolve({brands:brands,mobile:")
                    .append(mobile ? "true" : "false")
                    .append(",platform:").append(jsString(platform))
                    .append(",platformVersion:")
                    .append(jsString(mobile ? "14.0.0" : "15.0.0"))
                    .append(",architecture:")
                    .append(jsString(mobile ? "" : "x86"))
                    .append(",bitness:").append(jsString(mobile ? "" : "64"))
                    .append(",model:")
                    .append(jsString(mobile ? "Pixel 8" : ""))
                    .append(",uaFullVersion:'131.0.0.0',")
                    .append("fullVersionList:[")
                    .append("{brand:'Chromium',version:'131.0.0.0'},")
                    .append("{brand:'Google Chrome',version:'131.0.0.0'},")
                    .append("{brand:'Not_A Brand',version:'24.0.0.0'}]});},")
                    .append("toJSON:function(){return{brands:brands,mobile:")
                    .append(mobile ? "true" : "false")
                    .append(",platform:").append(jsString(platform))
                    .append("};}};");
            js.append("def(Navigator.prototype,'userAgentData',uad);");
        }
        js.append("}catch(e){}})();");
        return js.toString();
    }

    /** Single-quoted JS string literal with the dangerous chars escaped. */
    public static String jsString(String s) {
        if (s == null) s = "";
        StringBuilder out = new StringBuilder("'");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': out.append("\\\\"); break;
                case '\'': out.append("\\'"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '<': out.append("\\u003c"); break;
                default: out.append(c);
            }
        }
        return out.append('\'').toString();
    }

    // ---------- proxy ----------
    public static final String[] PROXY_TYPES = {"http", "https", "socks5"};
    public static final String[] PROXY_TYPE_LABELS = {"HTTP", "HTTPS", "SOCKS5"};

    public static String normalizeProxyType(String type) {
        String t = norm(type).toLowerCase(Locale.ROOT);
        if ("socks".equals(t)) t = "socks5";
        for (String known : PROXY_TYPES) {
            if (known.equals(t)) return t;
        }
        return "http";
    }

    public static String proxyTypeLabel(String type) {
        String t = normalizeProxyType(type);
        for (int i = 0; i < PROXY_TYPES.length; i++) {
            if (PROXY_TYPES[i].equals(t)) return PROXY_TYPE_LABELS[i];
        }
        return "HTTP";
    }

    /** Port text -> 1..65535, or 0 when empty/invalid. */
    public static int parsePort(String text) {
        String t = norm(text);
        if (t.isEmpty()) return 0;
        try {
            int port = Integer.parseInt(t);
            return (port >= 1 && port <= 65535) ? port : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Hostname or IPv4 literal; no scheme, port, path or userinfo. */
    public static boolean isValidProxyHost(String host) {
        String h = norm(host);
        if (h.isEmpty() || h.length() > 253) return false;
        if (h.startsWith(".") || h.endsWith(".") || h.contains("..")) {
            return false;
        }
        for (int i = 0; i < h.length(); i++) {
            char c = h.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '.';
            if (!ok) return false;
        }
        for (String label : h.split("\\.")) {
            if (label.isEmpty() || label.startsWith("-")
                    || label.endsWith("-")) {
                return false;
            }
        }
        return true;
    }

    /**
     * Validate a proxy config. Returns a Vietnamese error message,
     * or null when valid. A disabled proxy may hold a partial draft
     * (host/port typed but not switched on yet); an enabled proxy
     * must be complete. Password without username is rejected.
     */
    public static String validateProxy(boolean enabled, String type,
                                       String host, int port,
                                       String user, String password) {
        String h = norm(host);
        String u = norm(user);
        String pw = password == null ? "" : password;
        if (!h.isEmpty() && !isValidProxyHost(h)) {
            return "Máy chủ proxy không hợp lệ (chỉ tên miền hoặc IP,"
                    + " không kèm http:// hay cổng)";
        }
        if (port < 0 || port > 65535) {
            return "Cổng proxy phải từ 1 đến 65535";
        }
        if (pw.length() > 0 && u.isEmpty()) {
            return "Đã nhập mật khẩu proxy thì cần tên đăng nhập";
        }
        if (u.indexOf('\n') >= 0 || pw.indexOf('\n') >= 0
                || u.indexOf('\r') >= 0 || pw.indexOf('\r') >= 0) {
            return "Tên đăng nhập/mật khẩu proxy không được chứa xuống hàng";
        }
        if (enabled) {
            if (h.isEmpty()) return "Bật proxy thì cần máy chủ proxy";
            if (port < 1) return "Bật proxy thì cần cổng (1–65535)";
        }
        return null;
    }

    public static String validateProxy(Config c) {
        if (c == null) return "Thiếu cấu hình proxy";
        return validateProxy(c.proxyEnabled, c.proxyType, c.proxyHost,
                c.proxyPort, c.proxyUser, c.proxyPassword);
    }

    /** AndroidX ProxyConfig rule, e.g. http://proxy.example.com:8080.
     *  Credentials are never embedded: ProxyConfig has no auth API. */
    public static String proxyRule(Config c) {
        if (c == null || !c.proxyEnabled) return null;
        if (validateProxy(c) != null) return null;
        return normalizeProxyType(c.proxyType) + "://"
                + norm(c.proxyHost).toLowerCase(Locale.ROOT)
                + ":" + c.proxyPort;
    }

    /**
     * Hosts that always bypass the proxy (ProxyConfig bypass
     * rules): loopback must never be sent to a remote proxy.
     * Fixed list, same approach as Rapid+; no user PAC/custom
     * bypass in this version.
     */
    public static String[] proxyBypassRules() {
        return new String[]{"localhost", "127.0.0.1", "::1"};
    }

    /** Short human summary for settings rows (never shows password). */
    public static String proxySummary(Config c) {
        if (c == null || norm(c.proxyHost).isEmpty()) return "Chưa đặt";
        String base = proxyTypeLabel(c.proxyType) + " · "
                + norm(c.proxyHost)
                + (c.proxyPort > 0 ? ":" + c.proxyPort : "");
        if (!norm(c.proxyUser).isEmpty()) base += " · có đăng nhập";
        return c.proxyEnabled ? base : base + " · đang tắt";
    }

    // ---------- privacy ----------
    /** Extra headers for main-frame loads we initiate ourselves.
     *  Subresource requests cannot be given headers without
     *  re-fetching them (which would break cookies/streaming), so
     *  DNT/GPC also gets a JS navigator override; both are signals
     *  sites may honour, not enforcement. */
    public static String[][] doNotTrackHeaders(boolean enabled) {
        if (!enabled) return new String[0][];
        return new String[][]{{"DNT", "1"}, {"Sec-GPC", "1"}};
    }

    public static String doNotTrackScript(boolean enabled) {
        if (!enabled) return "";
        return "(function(){try{"
                + "Object.defineProperty(Navigator.prototype,'doNotTrack',"
                + "{get:function(){return '1';},configurable:true});"
                + "Object.defineProperty(Navigator.prototype,"
                + "'globalPrivacyControl',"
                + "{get:function(){return true;},configurable:true});"
                + "}catch(e){}})();";
    }

    public static final String[] TIMEZONE_CHOICES = {
            "", "Asia/Ho_Chi_Minh", "Asia/Bangkok", "Asia/Singapore",
            "Asia/Tokyo", "Asia/Seoul", "Europe/London", "Europe/Paris",
            "America/New_York", "America/Chicago", "America/Los_Angeles",
            "Australia/Sydney", "UTC"
    };

    public static String timezoneLabel(String tz) {
        String t = norm(tz);
        return t.isEmpty() ? "Theo máy" : t;
    }

    public static boolean isValidTimezone(String tz) {
        String t = norm(tz);
        if (t.isEmpty()) return true; // empty = off / device timezone
        if (t.length() > 64) return false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '/' || c == '_'
                    || c == '-' || c == '+';
            if (!ok) return false;
        }
        return KNOWN_TIMEZONES.contains(t);
    }

    private static final Set<String> KNOWN_TIMEZONES =
            new HashSet<>(Arrays.asList(TimeZone.getAvailableIDs()));

    /**
     * JS timezone override: Intl defaults to the chosen zone and
     * Date.getTimezoneOffset reports that zone's offset. Honest
     * limits: JS-level only — the device timezone, Date#toString
     * zone name and the IP location do not change, and a page that
     * captured the original Intl/Date functions before injection
     * keeps the real values.
     */
    public static String timezoneScript(String tz) {
        String t = norm(tz);
        if (t.isEmpty() || !isValidTimezone(t)) return "";
        return "(function(){try{var TZ=" + jsString(t) + ";"
                + "if(window.__muselehaTz===TZ)return;window.__muselehaTz=TZ;"
                + "var OrigDTF=Intl.DateTimeFormat;"
                + "function DTF(locales,opts){opts=opts||{};"
                + "if(!opts.timeZone)opts=Object.assign({},opts,{timeZone:TZ});"
                + "return new OrigDTF(locales,opts);}"
                + "DTF.prototype=OrigDTF.prototype;"
                + "DTF.supportedLocalesOf=OrigDTF.supportedLocalesOf;"
                + "try{Intl.DateTimeFormat=DTF;}catch(e){}"
                + "var origOffset=Date.prototype.getTimezoneOffset;"
                + "Date.prototype.getTimezoneOffset=function(){try{"
                + "var parts=new OrigDTF('en-US',{timeZone:TZ,year:'numeric',"
                + "month:'2-digit',day:'2-digit',hour:'2-digit',"
                + "minute:'2-digit',second:'2-digit',hour12:false})"
                + ".formatToParts(this);var m={};"
                + "for(var i=0;i<parts.length;i++)m[parts[i].type]=parts[i].value;"
                + "var asUTC=Date.UTC(+m.year,+m.month-1,+m.day,"
                + "(+m.hour)%24,+m.minute,+m.second);"
                + "return Math.round((this.getTime()-asUTC)/60000);"
                + "}catch(e){return origOffset.call(this);}};"
                + "}catch(e){}})();";
    }

    /**
     * Identity/privacy script registered at document start via
     * AndroidX WebViewCompat.addDocumentStartJavaScript (1.9.13),
     * so it runs before the page's own first scripts instead of
     * racing them from onPageStarted. Contains only the
     * privacy-critical parts (navigator identity/userAgentData,
     * DNT/GPC, timezone); page tools (dark pages, unlock copy)
     * stay on the live-injection path. Every part is idempotent,
     * so the onPageStarted fallback injection can re-run safely
     * on devices without DOCUMENT_START_SCRIPT support.
     * Returns "" when nothing needs spoofing.
     */
    public static String documentStartScript(Config cfg,
                                             String effectiveUa) {
        if (cfg == null) return "";
        return identityScript(cfg.uaPreset, cfg.desktopSite, effectiveUa)
                + doNotTrackScript(cfg.doNotTrack)
                + timezoneScript(cfg.timezoneId);
    }

    // ---------- ad / tracker blocker ----------
    /** Hosts that must never be blocked: the app itself and the
     *  sign-in flows it depends on. Checked before the block list. */
    private static final String[] PROTECTED_SUFFIXES = {
            "muse.ai", "anthropic.com", "claude.ai",
            "accounts.google.com", "login.microsoftonline.com",
            "appleid.apple.com", "accounts.meta.com"
    };

    /** Small built-in tracker/ad domain list (suffix match, so
     *  subdomains are covered). Deliberately conservative: no
     *  general-purpose CDNs, no first-party app domains. */
    private static final String[] BLOCKED_SUFFIXES = {
            "doubleclick.net", "googlesyndication.com",
            "googleadservices.com", "google-analytics.com",
            "googletagmanager.com", "googletagservices.com",
            "connect.facebook.net", "hotjar.com", "mixpanel.com",
            "segment.io", "segment.com", "amplitude.com", "clarity.ms",
            "bat.bing.com", "ads.twitter.com", "analytics.twitter.com",
            "ads.linkedin.com", "px.ads.linkedin.com", "snap.licdn.com",
            "criteo.com", "criteo.net", "taboola.com", "outbrain.com",
            "amazon-adsystem.com", "scorecardresearch.com",
            "quantserve.com", "quantcast.com", "fullstory.com",
            "logrocket.com", "mouseflow.com", "smartlook.com",
            "adnxs.com", "rubiconproject.com", "pubmatic.com",
            "openx.net", "casalemedia.com", "moatads.com",
            "serving-sys.com", "2mdn.net", "adsrvr.org", "demdex.net",
            "omtrdc.net", "everesttech.net", "bluekai.com", "krxd.net",
            "rlcdn.com", "tapad.com", "bidswitch.net",
            "smartadserver.com", "adsafeprotected.com", "doubleverify.com",
            "mc.yandex.ru", "ads.yahoo.com", "advertising.com"
    };

    /** Host part of an http(s) URL, lowercased, or "" when absent. */
    public static String hostOf(String url) {
        if (url == null) return "";
        String u = url.trim();
        int scheme = u.indexOf("://");
        if (scheme < 0) return "";
        String rest = u.substring(scheme + 3);
        int end = rest.length();
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c == '/' || c == '?' || c == '#') { end = i; break; }
        }
        String authority = rest.substring(0, end);
        int at = authority.lastIndexOf('@');
        if (at >= 0) authority = authority.substring(at + 1);
        int colon = authority.indexOf(':');
        if (colon >= 0) authority = authority.substring(0, colon);
        return authority.toLowerCase(Locale.ROOT);
    }

    public static String pathOf(String url) {
        if (url == null) return "";
        int scheme = url.indexOf("://");
        if (scheme < 0) return "";
        int slash = url.indexOf('/', scheme + 3);
        if (slash < 0) return "/";
        String path = url.substring(slash);
        int cut = path.length();
        int q = path.indexOf('?');
        if (q >= 0) cut = Math.min(cut, q);
        int h = path.indexOf('#');
        if (h >= 0) cut = Math.min(cut, h);
        return path.substring(0, cut);
    }

    private static boolean suffixMatch(String host, String[] suffixes) {
        for (String suffix : suffixes) {
            if (host.equals(suffix) || host.endsWith("." + suffix)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isProtectedHost(String host) {
        return host != null && suffixMatch(host.toLowerCase(Locale.ROOT),
                PROTECTED_SUFFIXES);
    }

    /**
     * Should this subresource request be blocked? Main-frame
     * navigations are never blocked (the user asked for that page),
     * protected hosts are never blocked, and only http(s) counts.
     * The Facebook pixel endpoint (facebook.com/tr) is matched by
     * path so facebook.com itself stays reachable for sign-in.
     */
    public static boolean isBlockedUrl(String url, boolean isMainFrame) {
        if (isMainFrame || url == null) return false;
        String u = url.trim().toLowerCase(Locale.ROOT);
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            return false;
        }
        String host = hostOf(u);
        if (host.isEmpty() || isProtectedHost(host)) return false;
        if ((host.equals("facebook.com") || host.equals("www.facebook.com"))
                && pathOf(u).startsWith("/tr")) {
            return true;
        }
        return suffixMatch(host, BLOCKED_SUFFIXES);
    }

    public static int blockedDomainCount() {
        return BLOCKED_SUFFIXES.length;
    }

    // ---------- page tools ----------
    /** Google Translate proxy URL for the current page (external). */
    public static String translateUrl(String pageUrl) {
        if (pageUrl == null) return null;
        String u = pageUrl.trim();
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            return null;
        }
        try {
            return "https://translate.google.com/translate?sl=auto&tl=vi&u="
                    + URLEncoder.encode(u, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return null;
        }
    }

    /**
     * Reader mode overlay: extracts the article/main text into a
     * clean overlay built with textContent (page text is never
     * injected as HTML). Tapping again removes the overlay.
     */
    public static String readerScript() {
        return "(function(){try{"
                + "var old=document.getElementById('museleha-reader');"
                + "if(old){old.remove();return 'off';}"
                + "var src=document.querySelector('article')"
                + "||document.querySelector('main')"
                + "||document.querySelector('[role=\"main\"]')"
                + "||document.body;"
                + "var blocks=src.querySelectorAll('h1,h2,h3,p,li,blockquote,pre');"
                + "var lines=[];"
                + "for(var i=0;i<blocks.length&&lines.length<400;i++){"
                + "var t=(blocks[i].innerText||'').trim();"
                + "if(t.length>=2)lines.push(t);}"
                + "if(!lines.length){var all=(src.innerText||'').trim();"
                + "if(all)lines=all.split(/\\n{2,}/).slice(0,400);}"
                + "if(!lines.length)return 'empty';"
                + "var dark=window.matchMedia&&window.matchMedia("
                + "'(prefers-color-scheme: dark)').matches;"
                + "var box=document.createElement('div');"
                + "box.id='museleha-reader';"
                + "box.style.cssText='position:fixed;inset:0;z-index:2147483647;"
                + "overflow:auto;padding:20px 18px 48px;"
                + "font:17px/1.65 Georgia,serif;'"
                + "+(dark?'background:#111418;color:#e8ecf2;'"
                + ":'background:#fdfcf8;color:#1c2128;');"
                + "var bar=document.createElement('div');"
                + "bar.style.cssText='display:flex;justify-content:space-between;"
                + "align-items:center;gap:12px;margin-bottom:14px;"
                + "font:600 13px/1.3 system-ui,sans-serif;';"
                + "var ttl=document.createElement('div');"
                + "ttl.textContent=document.title||'Chế độ đọc';"
                + "var btn=document.createElement('button');"
                + "btn.textContent='Đóng';"
                + "btn.style.cssText='padding:10px 18px;border-radius:999px;"
                + "border:1px solid currentColor;background:transparent;"
                + "color:inherit;font:600 14px system-ui,sans-serif;';"
                + "btn.onclick=function(){box.remove();};"
                + "bar.appendChild(ttl);bar.appendChild(btn);box.appendChild(bar);"
                + "for(var j=0;j<lines.length;j++){"
                + "var p=document.createElement('p');"
                + "p.style.cssText='margin:0 0 14px;white-space:pre-wrap;';"
                + "p.textContent=lines[j];box.appendChild(p);}"
                + "document.documentElement.appendChild(box);"
                + "box.scrollTop=0;return 'on';"
                + "}catch(e){return 'error';}})();";
    }

    /**
     * Dark-pages filter. Inverts the page and re-inverts media so
     * photos keep their colours. Known limit: a filter on <html>
     * makes fixed-position elements position against the page, and
     * already-dark pages become light — it is a blunt tool, off by
     * default, per account.
     */
    public static String darkPagesScript(boolean on) {
        if (!on) {
            return "(function(){try{var s=document.getElementById("
                    + "'museleha-dark');if(s)s.remove();}catch(e){}})();";
        }
        return "(function(){try{"
                + "if(document.getElementById('museleha-dark'))return;"
                + "var s=document.createElement('style');"
                + "s.id='museleha-dark';"
                + "s.textContent='html{filter:invert(1) hue-rotate(180deg)"
                + " !important;background:#fff !important;}'"
                + "+'img,video,canvas,picture,iframe,svg image{"
                + "filter:invert(1) hue-rotate(180deg) !important;}';"
                + "(document.head||document.documentElement).appendChild(s);"
                + "}catch(e){}})();";
    }

    /**
     * Unlock copying: force text selection on and neutralise the
     * page's copy/context-menu blockers. Capture-phase listeners
     * check a flag so toggling off restores page behaviour without
     * a reload (the listeners themselves stay but go inert).
     */
    public static String unlockCopyScript(boolean on) {
        if (!on) {
            return "(function(){try{window.__muselehaUnlock=false;"
                    + "var s=document.getElementById('museleha-unlock');"
                    + "if(s)s.remove();}catch(e){}})();";
        }
        return "(function(){try{window.__muselehaUnlock=true;"
                + "if(!document.getElementById('museleha-unlock')){"
                + "var s=document.createElement('style');"
                + "s.id='museleha-unlock';"
                + "s.textContent='*{user-select:text !important;"
                + "-webkit-user-select:text !important;}';"
                + "(document.head||document.documentElement).appendChild(s);}"
                + "if(!window.__muselehaUnlockHooked){"
                + "window.__muselehaUnlockHooked=true;"
                + "['copy','cut','contextmenu','selectstart','dragstart']"
                + ".forEach(function(name){"
                + "document.addEventListener(name,function(e){"
                + "if(window.__muselehaUnlock)e.stopPropagation();},true);});}"
                + "try{document.oncopy=null;document.oncontextmenu=null;"
                + "document.onselectstart=null;}catch(e){}"
                + "}catch(e){}})();";
    }
}
