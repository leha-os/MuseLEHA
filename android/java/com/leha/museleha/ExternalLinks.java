package com.leha.museleha;

import java.net.URI;
import java.util.Locale;

/**
 * 1.9.7 external-link classification (pure logic, JVM-testable).
 * A user tap to http/https outside Muse/auth hosts opens the
 * system browser. Internal Muse navigation, sign-in flows and
 * same-host navigation stay in the app; file/Drive downloads are
 * handled before this is consulted.
 */
public final class ExternalLinks {
    private ExternalLinks() {}

    private static final String[] INTERNAL_SUFFIXES = {
            "muse.ai", "anthropic.com", "meta.com", "facebook.com",
            "instagram.com", "google.com", "googleapis.com",
            "gstatic.com", "youtube.com", "apple.com", "microsoft.com",
            "microsoftonline.com", "live.com", "openai.com",
            "chatgpt.com"};

    public static String hostOf(String url) {
        try {
            String h = new URI(String.valueOf(url)).getHost();
            return h == null ? "" : h.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return "";
        }
    }

    public static boolean isInternalHost(String host) {
        if (host == null || host.isEmpty()) return true;
        String h = host.toLowerCase(Locale.ROOT);
        for (String suf : INTERNAL_SUFFIXES) {
            if (h.equals(suf) || h.endsWith("." + suf)) return true;
        }
        String[] parts = h.split("\\.");
        if (parts.length > 2) {
            String first = parts[0];
            if (first.equals("accounts") || first.equals("login")
                    || first.equals("auth") || first.equals("oauth")
                    || first.equals("signin") || first.equals("sign-in")
                    || first.equals("sso") || first.equals("id")) {
                return true;
            }
        }
        return false;
    }

    /** True when a tapped link should leave the app for the browser. */
    public static boolean isExternal(String url, String currentUrl) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.ROOT);
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            return false;
        }
        String host = hostOf(url);
        if (host.isEmpty() || isInternalHost(host)) return false;
        String cur = hostOf(currentUrl);
        // Same-site navigation inside an app/service page stays.
        if (!cur.isEmpty() && (host.equals(cur)
                || host.endsWith("." + cur) || cur.endsWith("." + host))) {
            return false;
        }
        return true;
    }
}
