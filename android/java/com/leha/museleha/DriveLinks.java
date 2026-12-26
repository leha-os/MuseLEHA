package com.leha.museleha;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.ArrayList;
import java.util.List;

/** Pure-Java Google Drive download helpers (JVM-testable).
 *  Drive serves an HTML confirm / virus-scan interstitial for large or
 *  unscanned files instead of the file itself; the real file URL hides in
 *  a form (action + hidden inputs id/export/confirm/uuid) or a link to
 *  drive.usercontent.google.com. Following it with the account cookies
 *  yields the binary. Also rewrites Drive view/share URLs to the direct
 *  download endpoint so the interstitial is the only HTML hop. */
public final class DriveLinks {
    private DriveLinks() {}

    private static final Pattern FILE_ID = Pattern.compile(
            "(?:drive\\.google\\.com/(?:file/d/|open\\?[^#]*\\bid=|uc\\?[^#]*\\bid=)"
            + "|docs\\.google\\.com/[^/]+/d/"
            + "|drive\\.usercontent\\.google\\.com/download\\?[^#]*\\bid=)"
            + "([A-Za-z0-9_-]{10,})");
    private static final Pattern FORM = Pattern.compile(
            "(?is)<form[^>]+action=[\"']([^\"']+)[\"'][^>]*>(.*?)</form>");
    private static final Pattern INPUT = Pattern.compile(
            "(?is)\\bname=[\"']([^\"']+)[\"']");
    private static final Pattern INPUT_TAG = Pattern.compile(
            "(?is)<input\\b[^>]*>");
    private static final Pattern VALUE = Pattern.compile(
            "(?is)value=[\"']([^\"']*)[\"']");
    private static final Pattern HREF = Pattern.compile(
            "(?is)href=[\"']([^\"']*(?:drive\\.usercontent\\.google\\.com"
            + "|/uc\\?[^\"']*export=download|confirm=)[^\"']*)[\"']");

    public static String fileId(String url) {
        if (url == null) return null;
        Matcher m = FILE_ID.matcher(url);
        if (m.find()) return m.group(1);
        Matcher q = Pattern.compile("[?&]id=([A-Za-z0-9_-]{10,})").matcher(url);
        return isDriveUrl(url) && q.find() ? q.group(1) : null;
    }

    /** A concrete Drive file (not a folder/home page). */
    public static boolean isDriveFileUrl(String url) {
        return fileId(url) != null && !url.contains("/folders/");
    }

    /** Native Google Docs/Sheets/Slides/Drawings export endpoint, or
     *  null for ordinary Drive files. A /document/d/<id>/edit link has
     *  no downloadable original; usercontent would bounce to HTML. */
    public static String nativeExportUrl(String url) {
        if (url == null) return null;
        Matcher m = Pattern.compile(
            "docs\\.google\\.com/(document|spreadsheets|presentation|drawings)/d/([A-Za-z0-9_-]{10,})")
            .matcher(url);
        if (!m.find()) return null;
        String type = m.group(1);
        String format = "document".equals(type) ? "docx"
                : "spreadsheets".equals(type) ? "xlsx"
                : "presentation".equals(type) ? "pptx" : "pdf";
        return "https://docs.google.com/" + type + "/d/" + m.group(2)
                + "/export?format=" + format;
    }

    /** Endpoints to try, in order, when one returns HTML/login/403. */
    public static List<String> alternateUrls(String url) {
        List<String> out = new ArrayList<>();
        String id = fileId(url);
        if (id == null) { if (url != null) out.add(url); return out; }
        String nativeExport = nativeExportUrl(url);
        if (nativeExport != null) out.add(nativeExport);
        out.add("https://drive.usercontent.google.com/download?id=" + id
                + "&export=download&confirm=t");
        // A second Google account signed into the same profile can make
        // the bare endpoint bounce to a login page; authuser=0 pins the
        // first account, which is the one the chat link was opened with.
        out.add("https://drive.usercontent.google.com/download?id=" + id
                + "&export=download&confirm=t&authuser=0");
        out.add("https://drive.google.com/uc?export=download&confirm=t&id=" + id);
        out.add("https://docs.google.com/uc?export=download&confirm=t&id=" + id);
        if (!out.contains(url)) out.add(url);
        return out;
    }

    public static boolean isDriveUrl(String url) {
        return url != null && (url.contains("drive.google.com")
                || url.contains("drive.usercontent.google.com")
                || url.contains("docs.google.com"));
    }

    /** View/share/uc URL -> direct download URL; other URLs unchanged. */
    public static String directDownloadUrl(String url) {
        if (url == null) return null;
        String nativeExport = nativeExportUrl(url);
        if (nativeExport != null && !url.contains("/export")) {
            return nativeExport;
        }
        if (url.contains("drive.usercontent.google.com")
                && (url.contains("confirm=") || url.contains("uuid="))) {
            return url;
        }
        Matcher m = FILE_ID.matcher(url);
        if (m.find()) {
            String out = "https://drive.usercontent.google.com/download?id="
                    + m.group(1) + "&export=download&confirm=t";
            Matcher au = Pattern.compile("[?&]authuser=(\\d+)").matcher(url);
            if (au.find()) out += "&authuser=" + au.group(1);
            return out;
        }
        return url;
    }

    /**
     * Extract the confirmed-download URL from a Drive HTML interstitial,
     * or null when the page is not a Drive confirm page (login/error).
     * baseUrl resolves relative form actions.
     */
    public static String confirmUrlFromHtml(String html, String baseUrl) {
        if (html == null) return null;
        String page = html.replace("&amp;", "&");
        Matcher f = FORM.matcher(page);
        while (f.find()) {
            String action = f.group(1).trim();
            String body = f.group(2);
            if (!action.contains("usercontent") && !action.contains("/uc")
                    && !body.contains("confirm") && !body.contains("uuid")) {
                continue;
            }
            StringBuilder qs = new StringBuilder();
            Matcher in = INPUT_TAG.matcher(body);
            while (in.find()) {
                String tag = in.group(0);
                Matcher n = INPUT.matcher(tag);
                if (!n.find()) continue;
                Matcher v = VALUE.matcher(tag);
                String val = v.find() ? v.group(1) : "";
                if (qs.length() > 0) qs.append('&');
                qs.append(enc(n.group(1))).append('=').append(enc(val));
            }
            String abs = absolutize(action, baseUrl);
            if (qs.length() == 0) return abs;
            return abs + (abs.contains("?") ? "&" : "?") + qs;
        }
        Matcher h = HREF.matcher(page);
        if (h.find()) return absolutize(h.group(1).trim(), baseUrl);
        // JSON-embedded downloadUrl / script redirect (escaped slashes
        // and \u0026 separators) used by newer Drive interstitials.
        String unescaped = page.replace("\\/", "/")
                .replace("\\u0026", "&").replace("\\u003d", "=");
        Matcher json = Pattern.compile(
            "(?is)\"(?:downloadUrl|download_url)\"\\s*:\\s*\""
            + "(https:[^\"]*(?:usercontent|export=download)[^\"]*)\"")
            .matcher(unescaped);
        if (json.find()) return absolutize(json.group(1).trim(), baseUrl);
        Matcher loc = Pattern.compile(
            "(?is)(?:window\\.location(?:\\.href)?\\s*=|location\\.replace\\()"
            + "\\s*[\"']([^\"']*(?:drive\\.usercontent\\.google\\.com"
            + "|/uc\\?[^\"']*export=download)[^\"']*)[\"']")
            .matcher(unescaped);
        if (loc.find()) return absolutize(loc.group(1).trim(), baseUrl);
        Matcher meta = Pattern.compile(
            "(?is)<meta[^>]+http-equiv=[\"']refresh[\"'][^>]+content=[\"'][^;]*;\\s*url=([^\"']+)[\"']")
            .matcher(page);
        if (meta.find()) return absolutize(meta.group(1).trim(), baseUrl);
        // Legacy download_warning cookie flow: confirm token in page.
        Matcher c = Pattern.compile("confirm=([A-Za-z0-9_-]+)").matcher(page);
        if (c.find() && isDriveUrl(baseUrl)) {
            String direct = directDownloadUrl(baseUrl);
            if (!direct.equals(baseUrl)) {
                return direct.replace("confirm=t", "confirm=" + c.group(1));
            }
        }
        return null;
    }

    /**
     * A chat-card suggestion is only trusted for a Drive file when it
     * carries a real file extension; link text that is just the URL or
     * the "/view" path segment must not rename the download (the
     * Content-Disposition original name wins instead).
     */
    public static String suggestedName(String url, String suggested) {
        if (suggested == null) return null;
        String s = suggested.trim();
        if (s.isEmpty() || s.contains("://")) return null;
        if (isDriveFileUrl(url)
                && !s.matches("(?i).+\\.[a-z0-9]{1,10}$")) return null;
        return s;
    }

    /** True when a redirect/HTML hop landed on a Google sign-in page. */
    public static boolean isLoginUrl(String url) {
        return url != null && (url.contains("accounts.google.com")
                || url.contains("/ServiceLogin")
                || url.contains("accounts.youtube.com"));
    }

    public static boolean looksLikeInterstitial(String html) {
        if (html == null) return false;
        String s = html.toLowerCase();
        return s.contains("drive.usercontent.google.com")
                || s.contains("download anyway")
                || s.contains("vẫn tải xuống")
                || s.contains("can't scan this file")
                || s.contains("không thể quét")
                || (s.contains("confirm") && s.contains("uuid"));
    }

    static String absolutize(String url, String base) {
        if (url.startsWith("http://") || url.startsWith("https://")) return url;
        try {
            return new java.net.URL(new java.net.URL(base), url).toString();
        } catch (Exception e) {
            return url;
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(URLDecoder.decode(s, "UTF-8"), "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s;
        }
    }
}
