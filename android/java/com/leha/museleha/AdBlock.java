package com.leha.museleha;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * EasyList-style ad/tracker blocker (1.9.15, Pawxy/Rapid lesson,
 * written from scratch): network rules "||domain^",
 * "||domain/path", plain host lines, "@@" exceptions and "##"
 * cosmetic rules (generic and per-domain). First-party requests
 * (same registrable site as the page) are exempt so muse.ai and
 * sign-in flows never break; protected auth/app hosts are never
 * blocked; a per-profile allowlist of page sites disables blocking
 * there. Pure logic, JVM testable; Desktop mirrors in adblock.js.
 *
 * Perf: rules compile once into hash sets; matching walks host
 * labels (a handful of set lookups), no regex on the hot path.
 * When adblock is off, callers never build or query a matcher.
 */
public final class AdBlock {
    private AdBlock() {}

    public static final class Rules {
        public final Set<String> blockHosts = new HashSet<>();
        public final List<String> blockPaths = new ArrayList<>(); // host/path
        public final Set<String> exceptionHosts = new HashSet<>();
        public final List<String> exceptionPaths = new ArrayList<>();
        public final List<String> genericCosmetic = new ArrayList<>();
        /** domain -> selectors */
        public final java.util.Map<String, List<String>> cosmetic =
                new java.util.HashMap<>();
        public int total;
        public int skipped;
        // host -> paths index (built by indexPaths) so matching a
        // downloaded EasyList never scans every path rule.
        public final java.util.Map<String, List<String>>
                blockPathIndex = new java.util.HashMap<>();
        public final java.util.Map<String, List<String>>
                exceptionPathIndex = new java.util.HashMap<>();

        public void indexPaths() {
            blockPathIndex.clear();
            exceptionPathIndex.clear();
            for (String r : blockPaths) addPath(blockPathIndex, r);
            for (String r : exceptionPaths) {
                addPath(exceptionPathIndex, r);
            }
        }

        private static void addPath(
                java.util.Map<String, List<String>> map, String rule) {
            int slash = rule.indexOf('/');
            if (slash < 0) return;
            map.computeIfAbsent(rule.substring(0, slash),
                    k -> new ArrayList<>())
                    .add(rule.substring(slash));
        }

        public int networkCount() {
            return blockHosts.size() + blockPaths.size();
        }
        public int cosmeticCount() {
            int n = genericCosmetic.size();
            for (List<String> v : cosmetic.values()) n += v.size();
            return n;
        }
    }

    /** Parse EasyList-style text. Unknown/unsupported lines are
     *  counted as skipped, never fatal. Size-capped by caller. */
    public static Rules parse(String text) {
        Rules r = new Rules();
        if (text == null) return r;
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("!")
                    || line.startsWith("[") || line.startsWith("# ")) {
                continue;
            }
            r.total++;
            try {
                if (!parseLine(r, line)) r.skipped++;
            } catch (Exception e) {
                r.skipped++;
            }
        }
        r.indexPaths();
        return r;
    }

    private static boolean parseLine(Rules r, String line) {
        // Cosmetic: [domains]##selector  (also #@# exception: skip)
        int cos = line.indexOf("##");
        if (cos >= 0 && !line.startsWith("||")
                && !line.startsWith("@@")) {
            String domains = line.substring(0, cos).trim();
            String selector = line.substring(cos + 2).trim();
            if (selector.isEmpty() || selector.length() > 300
                    || selector.contains("{") || selector.contains("}")
                    || selector.contains("<")) return false;
            if (domains.isEmpty()) {
                r.genericCosmetic.add(selector);
                return true;
            }
            boolean any = false;
            for (String d : domains.split(",")) {
                String dom = cleanHost(d.trim());
                if (dom.isEmpty() || d.trim().startsWith("~")) continue;
                r.cosmetic.computeIfAbsent(dom,
                        k -> new ArrayList<>()).add(selector);
                any = true;
            }
            return any;
        }
        if (line.contains("#@#") || line.contains("#$#")
                || line.contains("#%#")) return false; // unsupported
        boolean exception = line.startsWith("@@");
        String body = exception ? line.substring(2) : line;
        // Drop rule options ($third-party etc.): we apply our own
        // first-party policy instead of EasyList option semantics.
        int dollar = body.indexOf('$');
        if (dollar >= 0) body = body.substring(0, dollar);
        body = body.trim();
        if (body.startsWith("||")) body = body.substring(2);
        else if (body.startsWith("|")) body = body.substring(1);
        if (body.endsWith("^")) body = body.substring(0, body.length() - 1);
        if (body.endsWith("|")) body = body.substring(0, body.length() - 1);
        if (body.isEmpty() || body.contains("*")
                || body.contains(" ")) return false;
        int slash = body.indexOf('/');
        String host = cleanHost(slash >= 0
                ? body.substring(0, slash) : body);
        if (host.isEmpty() || !host.contains(".")) return false;
        if (slash >= 0) {
            String path = body.substring(slash).toLowerCase(Locale.ROOT);
            if (path.length() > 200) return false;
            (exception ? r.exceptionPaths : r.blockPaths)
                    .add(host + path);
        } else {
            (exception ? r.exceptionHosts : r.blockHosts).add(host);
        }
        return true;
    }

    static String cleanHost(String h) {
        if (h == null) return "";
        String s = h.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("*.")) s = s.substring(2);
        if (s.startsWith(".")) s = s.substring(1);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(0, colon);
        if (!s.matches("[a-z0-9._-]+")) return "";
        return s;
    }

    private static final String[] PROTECTED = {
            "muse.ai", "anthropic.com", "claude.ai", "meta.ai",
            "accounts.google.com", "login.microsoftonline.com",
            "appleid.apple.com", "accounts.meta.com", "auth0.com",
            "okta.com"
    };
    private static final Set<String> TWO_LABEL = new HashSet<>(
            java.util.Arrays.asList("co.uk", "org.uk", "com.vn",
                    "net.vn", "org.vn", "com.au", "net.au", "co.jp",
                    "com.br", "com.cn", "com.tw", "co.kr", "com.sg",
                    "com.my", "co.id"));

    /** Registrable site (eTLD+1 approximation). */
    public static String siteOf(String host) {
        String h = cleanHost(host);
        if (h.isEmpty()) return "";
        String[] labels = h.split("\\.");
        if (labels.length <= 2) return h;
        String last2 = labels[labels.length - 2] + "."
                + labels[labels.length - 1];
        if (TWO_LABEL.contains(last2)) {
            return labels[labels.length - 3] + "." + last2;
        }
        return last2;
    }

    public static boolean isProtectedHost(String host) {
        String h = cleanHost(host);
        if (h.isEmpty()) return true;
        for (String s : PROTECTED) {
            if (h.equals(s) || h.endsWith("." + s)) return true;
        }
        String[] labels = h.split("\\.");
        if (labels.length > 2) {
            String first = labels[0];
            if (first.equals("accounts") || first.equals("login")
                    || first.equals("auth") || first.equals("oauth")
                    || first.equals("signin") || first.equals("sso")) {
                return true;
            }
        }
        return false;
    }

    private static boolean hostIn(Set<String> set, String host) {
        String h = host;
        while (true) {
            if (set.contains(h)) return true;
            int dot = h.indexOf('.');
            if (dot < 0) return false;
            h = h.substring(dot + 1);
            if (!h.contains(".")) return set.contains(h);
        }
    }

    private static boolean pathIn(
            java.util.Map<String, List<String>> index, String host,
            String path) {
        String h = host;
        while (true) {
            List<String> paths = index.get(h);
            if (paths != null) {
                for (String p : paths) {
                    if (path.startsWith(p)) return true;
                }
            }
            int dot = h.indexOf('.');
            if (dot < 0) return false;
            h = h.substring(dot + 1);
            if (!h.contains(".")) {
                paths = index.get(h);
                if (paths != null) {
                    for (String p : paths) {
                        if (path.startsWith(p)) return true;
                    }
                }
                return false;
            }
        }
    }

    /** Allowlist entries: page sites (host or site) where blocking
     *  is fully off. Parsed from comma/space separated text. */
    public static Set<String> parseAllowlist(String text) {
        Set<String> out = new HashSet<>();
        if (text == null) return out;
        for (String part : text.split("[,\\s]+")) {
            String h = cleanHost(part);
            if (!h.isEmpty()) out.add(h);
        }
        return out;
    }

    public static final class Matcher {
        public final Rules rules;
        public final Set<String> allowlist;
        public long blocked;
        public long allowedByException;

        public Matcher(Rules rules, Set<String> allowlist) {
            this.rules = rules == null ? new Rules() : rules;
            this.allowlist = allowlist == null
                    ? new HashSet<>() : allowlist;
        }

        /**
         * Should this subresource be blocked? Never main-frame,
         * never protected hosts, never first-party (same site as
         * the page), never on allowlisted page sites; "@@"
         * exceptions win over block rules.
         */
        public boolean shouldBlock(String url, String pageUrl,
                                   boolean isMainFrame) {
            if (isMainFrame || url == null) return false;
            String u = url.trim().toLowerCase(Locale.ROOT);
            if (!u.startsWith("http://") && !u.startsWith("https://")) {
                return false;
            }
            String host = Sandbox.hostOf(u);
            if (host.isEmpty() || isProtectedHost(host)) return false;
            String pageHost = pageUrl == null ? ""
                    : Sandbox.hostOf(pageUrl.toLowerCase(Locale.ROOT));
            if (!pageHost.isEmpty()) {
                if (siteOf(host).equals(siteOf(pageHost))) return false;
                if (hostIn(allowlist, pageHost)
                        || allowlist.contains(siteOf(pageHost))) {
                    return false;
                }
            }
            String path = Sandbox.pathOf(u);
            if (hostIn(rules.exceptionHosts, host)
                    || pathIn(rules.exceptionPathIndex, host, path)) {
                allowedByException++;
                return false;
            }
            boolean hit = hostIn(rules.blockHosts, host)
                    || pathIn(rules.blockPathIndex, host, path)
                    || Sandbox.isBlockedUrl(u, false);
            if (hit) blocked++;
            return hit;
        }

        /** Cosmetic CSS for a page host (generic + domain rules),
         *  capped so a huge list cannot bloat the page. */
        public String cosmeticCss(String pageHost) {
            String host = cleanHost(pageHost);
            if (host.isEmpty() || isProtectedHost(host)
                    || hostIn(allowlist, host)) return "";
            List<String> sels = new ArrayList<>();
            sels.addAll(rules.genericCosmetic);
            String h = host;
            while (true) {
                List<String> v = rules.cosmetic.get(h);
                if (v != null) sels.addAll(v);
                int dot = h.indexOf('.');
                if (dot < 0) break;
                h = h.substring(dot + 1);
            }
            if (sels.isEmpty()) return "";
            StringBuilder css = new StringBuilder();
            for (String sel : sels) {
                if (css.length() + sel.length() + 1
                        > Perf.COSMETIC_CSS_BUDGET) break;
                if (css.length() > 0) css.append(',');
                css.append(sel);
            }
            if (css.length() == 0) return "";
            return css + "{display:none!important}";
        }

        /** JS that applies cosmetic CSS once (idempotent). */
        public String cosmeticScript(String pageHost) {
            String css = cosmeticCss(pageHost);
            if (css.isEmpty()) return "";
            String esc = css.replace("\\", "\\\\").replace("'", "\\'");
            return "(function(){try{if(document.getElementById("
                    + "'museleha-adblock-css'))return;"
                    + "var s=document.createElement('style');"
                    + "s.id='museleha-adblock-css';s.textContent='"
                    + esc + "';(document.head||document.documentElement)"
                    + ".appendChild(s);}catch(e){}})();";
        }
    }

    /** Optional remote list URL: https only, no credentials. */
    public static boolean validUpdateUrl(String url) {
        if (url == null) return false;
        String u = url.trim();
        if (!u.toLowerCase(Locale.ROOT).startsWith("https://")) {
            return false;
        }
        String host = Sandbox.hostOf(u.toLowerCase(Locale.ROOT));
        return !host.isEmpty() && host.contains(".")
                && !u.contains("@") && u.length() <= 500;
    }

    /** Bundled curated list (own selection of well-known ad/tracker
     *  hosts + common cosmetic selectors; not copied from any
     *  browser's list). Sandbox.BLOCKED_SUFFIXES still applies. */
    public static final String BUNDLED_RULES =
            "! MuseLEHA curated ad/tracker rules (1.9.15)\n"
            + "||doubleclick.net^\n||googlesyndication.com^\n"
            + "||googleadservices.com^\n||google-analytics.com^\n"
            + "||googletagmanager.com^\n||googletagservices.com^\n"
            + "||adservice.google.com^\n||2mdn.net^\n"
            + "||connect.facebook.net^\n||analytics.twitter.com^\n"
            + "||ads-twitter.com^\n||snap.licdn.com^\n"
            + "||px.ads.linkedin.com^\n||bat.bing.com^\n"
            + "||clarity.ms^\n||hotjar.com^\n||fullstory.com^\n"
            + "||mouseflow.com^\n||mixpanel.com^\n||segment.io^\n"
            + "||segment.com^\n||amplitude.com^\n"
            + "||scorecardresearch.com^\n||quantserve.com^\n"
            + "||quantcast.com^\n||adnxs.com^\n||adsrvr.org^\n"
            + "||amazon-adsystem.com^\n||criteo.com^\n||criteo.net^\n"
            + "||taboola.com^\n||outbrain.com^\n||pubmatic.com^\n"
            + "||rubiconproject.com^\n||openx.net^\n"
            + "||smartadserver.com^\n||teads.tv^\n||moatads.com^\n"
            + "||adsafeprotected.com^\n||doubleverify.com^\n"
            + "||mc.yandex.ru^\n||ads.yahoo.com^\n||advertising.com^\n"
            + "||adform.net^\n||bidswitch.net^\n||media.net^\n"
            + "||mgid.com^\n||revcontent.com^\n||demdex.net^\n"
            + "||omtrdc.net^\n||everesttech.net^\n||bluekai.com^\n"
            + "||krxd.net^\n||rlcdn.com^\n||tapad.com^\n"
            + "||serving-sys.com^\n||casalemedia.com^\n"
            + "||smartlook.com^\n||logrocket.com^\n"
            + "||ads.linkedin.com^\n||ads.twitter.com^\n"
            + "@@||connect.facebook.net/en_US/fbevents.js\n"
            + "##.adsbygoogle\n##ins.adsbygoogle\n"
            + "##[id^=\"google_ads_\"]\n##[id^=\"div-gpt-ad\"]\n"
            + "##.ad-banner\n##.ad-container\n##.advertisement\n"
            + "##iframe[src*=\"doubleclick\"]\n"
            + "##iframe[src*=\"googlesyndication\"]\n"
            + "youtube.com##.ytp-ad-overlay-container\n"
            + "youtube.com##ytd-ad-slot-renderer\n";

    private static volatile Matcher bundled;

    /** Bundled matcher, built lazily only when adblock is on. */
    public static Matcher bundledMatcher(Set<String> allowlist) {
        Matcher m = bundled;
        if (m == null) {
            m = new Matcher(parse(BUNDLED_RULES), allowlist);
            bundled = m;
            return m;
        }
        if (allowlist != null && !allowlist.equals(m.allowlist)) {
            return new Matcher(m.rules, allowlist);
        }
        return m;
    }
}
