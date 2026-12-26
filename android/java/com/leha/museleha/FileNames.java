package com.leha.museleha;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java download filename resolution (unit-testable on the JVM).
 * Priority: Content-Disposition filename/filename*, then the URL's last
 * path segment, then a validated suggested name. The host/domain is NEVER
 * used as a filename, the real extension is preserved, and a missing
 * extension is inferred from the MIME type. This fixes 1.1.0 downloads
 * landing as e.g. "muse.ai" with the .apk extension lost.
 */
public final class FileNames {
    private FileNames() {}

    private static final Set<String> KNOWN_EXT = new HashSet<>();
    private static final Set<String> TLD_EXT = new HashSet<>();
    private static final Map<String, String> MIME_EXT = new HashMap<>();
    /** Placeholder extensions that must never survive to disk (1.4.1 .bin bug). */
    private static final Set<String> GENERIC_EXT = new HashSet<>();

    static {
        String[] known = {"apk","zip","rar","7z","tar","gz","pdf","doc","docx",
                "xls","xlsx","ppt","pptx","txt","md","csv","json","xml","html",
                "htm","png","jpg","jpeg","gif","webp","svg","bmp","heic","mp4",
                "mov","webm","mkv","avi","m4v","mp3","wav","m4a","ogg","flac",
                "aac","epub","odt","ods","odp","rtf","log","exe","dmg","iso","jar",
                "msi","pkg","deb","rpm","bz2","xz","zst","xapk","apks","aab",
                "mobi","azw3","psd","ai","sketch","fig","blend","dwg","dxf",
                "step","stp","stl","obj","fbx","unitypackage","db","sqlite",
                "bak","img","bin2","woff","woff2","ttf","otf","heic","heif",
                "avif","tiff","tif","raw","cr2","nef","dng","opus","mid","midi"};
        for (String e : known) KNOWN_EXT.add(e);
        String[] tld = {"ai","com","net","org","io","vn","co","me","app","dev",
                "xyz","info","biz","gov","edu","uk","us","de","jp","kr","cn"};
        for (String e : tld) TLD_EXT.add(e);
        for (String e : new String[]{"bin","tmp","temp","download","part","crdownload","file","data"}) GENERIC_EXT.add(e);
        MIME_EXT.put("application/vnd.android.package-archive", "apk");
        MIME_EXT.put("application/zip", "zip");
        MIME_EXT.put("application/x-zip-compressed", "zip");
        MIME_EXT.put("application/pdf", "pdf");
        MIME_EXT.put("application/msword", "doc");
        MIME_EXT.put("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx");
        MIME_EXT.put("application/vnd.ms-excel", "xls");
        MIME_EXT.put("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx");
        MIME_EXT.put("application/vnd.ms-powerpoint", "ppt");
        MIME_EXT.put("application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx");
        MIME_EXT.put("text/plain", "txt");
        MIME_EXT.put("text/markdown", "md");
        MIME_EXT.put("text/csv", "csv");
        MIME_EXT.put("application/json", "json");
        MIME_EXT.put("image/png", "png");
        MIME_EXT.put("image/jpeg", "jpg");
        MIME_EXT.put("image/gif", "gif");
        MIME_EXT.put("image/webp", "webp");
        MIME_EXT.put("image/svg+xml", "svg");
        MIME_EXT.put("video/mp4", "mp4");
        MIME_EXT.put("video/quicktime", "mov");
        MIME_EXT.put("video/webm", "webm");
        MIME_EXT.put("audio/mpeg", "mp3");
        MIME_EXT.put("audio/wav", "wav");
        MIME_EXT.put("audio/x-wav", "wav");
        MIME_EXT.put("audio/ogg", "ogg");
        MIME_EXT.put("audio/flac", "flac");
        MIME_EXT.put("application/octet-stream", "");
    }

    /** Resolve the final file name. Never returns a domain/host name. */
    public static String resolve(String contentDisposition, String url,
                                 String suggested, String mimeType) {
        String host = hostOf(url);
        String name = fromContentDisposition(contentDisposition);
        if (!usable(name, host)) name = fromUrl(url);
        // Endpoint-style URL ("/download", no real extension): a suggested
        // card filename with a known extension is the original name.
        if (usable(name, host) && !KNOWN_EXT.contains(extensionOf(name))
                || usable(name, host) && GENERIC_EXT.contains(extensionOf(name))) {
            String sug = fromSuggested(suggested, host);
            if (usable(sug, host) && KNOWN_EXT.contains(extensionOf(sug))) {
                name = sug;
            }
        }
        if (!usable(name, host)) name = fromSuggested(suggested, host);
        if (!usable(name, host)) name = "tep-tai-ve";
        name = sanitize(name);
        // Preserve a real extension; replace a bogus/TLD extension or add a
        // missing one from the MIME type.
        String ext = extensionOf(name);
        String mimeExt = mimeExtension(mimeType);
        if (ext.isEmpty() || TLD_EXT.contains(ext) || GENERIC_EXT.contains(ext)) {
            String base = ext.isEmpty() ? name : name.substring(0, name.length() - ext.length() - 1);
            if (base.trim().isEmpty()) base = "tep-tai-ve";
            if (!mimeExt.isEmpty()) name = base + "." + mimeExt;
            else if (!ext.isEmpty()) name = base; // drop ".ai"-style suffix
        }
        return capLength(name);
    }


    /** True for URLs that are files, not pages: blob/data, known file
     *  extension, or a download/file/attachment endpoint. Page URLs such as
     *  muse.ai chat routes return false. */
    public static boolean isDownloadUrl(String url) {
        if (url == null) return false;
        String u = url.trim().toLowerCase(Locale.ROOT);
        if (u.startsWith("blob:") || u.startsWith("data:")) return true;
        if (!u.startsWith("http://") && !u.startsWith("https://")) return false;
        String path = u.split("[?#]")[0];
        String seg = path.substring(path.lastIndexOf('/') + 1);
        if (KNOWN_EXT.contains(extensionOf(seg))) return true;
        // Explicit download intent in the query, whatever the path:
        // ?download=1, ?export=download, ?attachment=..., dl=1.
        if (u.matches(".*[?&](download|dl|attachment)=[^&]*.*")
                || u.contains("export=download")) return true;
        return path.matches(".*/(download|downloads|attachments?|export)(/.*)?$")
                || (path.contains("/files/") && seg.contains("."));
    }

    /** MIME of a data: URL, or null. */
    public static String dataUrlMime(String url) {
        if (url == null || !url.toLowerCase(Locale.ROOT).startsWith("data:")) return null;
        String head = url.substring(5);
        int comma = head.indexOf(',');
        if (comma >= 0) head = head.substring(0, comma);
        head = head.replace(";base64", "").trim();
        return head.isEmpty() ? "text/plain" : head;
    }

    public static boolean isGenericExtension(String ext) {
        return ext != null && GENERIC_EXT.contains(ext.toLowerCase(Locale.ROOT));
    }

    /** Sniff real type from magic bytes. hintName disambiguates ZIP-family. */
    public static String sniffExtension(byte[] h, String hintName) {
        if (h == null || h.length < 3) return "";
        String hint = extensionOf(hintName == null ? "" : hintName);
        if (starts(h, 0x50,0x4B) && h.length > 3 && (h[2]==3||h[2]==5||h[2]==7)) {
            if (hint.equals("apk")||hint.equals("docx")||hint.equals("xlsx")
                    ||hint.equals("pptx")||hint.equals("jar")||hint.equals("epub")
                    ||hint.equals("odt")||hint.equals("ods")||hint.equals("odp")) return hint;
            return "zip";
        }
        if (starts(h, '%','P','D','F')) return "pdf";
        if (starts(h, 0x89,'P','N','G')) return "png";
        if (starts(h, 0xFF,0xD8,0xFF)) return "jpg";
        if (starts(h, 'G','I','F','8')) return "gif";
        if (starts(h,'R','I','F','F') && h.length>11 && h[8]=='W'&&h[9]=='E'&&h[10]=='B'&&h[11]=='P') return "webp";
        if (starts(h,'R','I','F','F') && h.length>11 && h[8]=='W'&&h[9]=='A'&&h[10]=='V'&&h[11]=='E') return "wav";
        if (starts(h,'B','M')) return "bmp";
        if (h.length>11 && h[4]=='f'&&h[5]=='t'&&h[6]=='y'&&h[7]=='p') {
            String brand = new String(h,8,4,StandardCharsets.US_ASCII);
            return brand.startsWith("qt") ? "mov" : "mp4";
        }
        if (starts(h,0x1A,0x45,0xDF,0xA3)) return "webm";
        if (starts(h,'I','D','3') || starts(h,0xFF,0xFB) || starts(h,0xFF,0xF3) || starts(h,0xFF,0xF2)) return "mp3";
        if (starts(h,'O','g','g','S')) return "ogg";
        if (starts(h,'f','L','a','C')) return "flac";
        if (starts(h,'R','a','r','!')) return "rar";
        if (starts(h,0x37,0x7A,0xBC,0xAF)) return "7z";
        if (starts(h,0x1F,0x8B)) return "gz";
        if (starts(h,'M','Z')) return "exe";
        if (starts(h,0x7F,'E','L','F')) return hint.isEmpty()||isGenericExtension(hint) ? "" : hint;
        String head = new String(h,0,Math.min(h.length,64),StandardCharsets.UTF_8)
                .trim().toLowerCase(Locale.ROOT);
        if (head.startsWith("<!doctype html")||head.startsWith("<html")) return "html";
        return "";
    }
    private static boolean starts(byte[] h, int... sig) {
        if (h.length < sig.length) return false;
        for (int i=0;i<sig.length;i++) if ((h[i]&0xFF)!=sig[i]) return false;
        return true;
    }

    /** Apply sniffed type: replace missing/generic ext, keep a real name.
     *  Never adds .bin; unknown content keeps name as-is (no extension). */
    public static String applySniffed(String name, byte[] head, String hintName) {
        String clean = sanitize(name);
        String ext = extensionOf(clean);
        String sniffed = sniffExtension(head, hintName != null ? hintName : clean);
        if (sniffed.isEmpty()) {
            if (isGenericExtension(ext)) {
                String base = clean.substring(0, clean.length()-ext.length()-1);
                return capLength(base.trim().isEmpty() ? "tep-tai-ve" : base);
            }
            return capLength(clean);
        }
        if (ext.equals(sniffed)) return capLength(clean);
        // Strong magic wins over generic/missing/wrong placeholder ext.
        if (ext.isEmpty() || isGenericExtension(ext) || TLD_EXT.contains(ext)
                || !KNOWN_EXT.contains(ext)) {
            String base = ext.isEmpty() ? clean
                    : clean.substring(0, clean.length()-ext.length()-1);
            if (base.trim().isEmpty()) base = "tep-tai-ve";
            return capLength(base + "." + sniffed);
        }
        return capLength(clean); // real ext already, trust original name
    }

    public static String resolveWithSniff(String cd, String url, String suggested,
                                          String mimeType, byte[] head) {
        String hint = fromSuggested(suggested, hostOf(url));
        String name = resolve(cd, url, suggested, mimeType);
        String out = applySniffed(name, head, hint != null ? hint : name);
        // Nameless endpoint ("/download") is not an original filename.
        String ext = extensionOf(out);
        String base = ext.isEmpty() ? out
                : out.substring(0, out.length() - ext.length() - 1);
        if (base.toLowerCase(Locale.ROOT).matches(
                "download|downloads|file|files|attachment|attachments|export")) {
            out = "tep-tai-ve" + (ext.isEmpty() ? "" : "." + ext);
        }
        return out;
    }

    /** True when an HTML response must not be saved as the expected file. */
    public static boolean isHtmlMismatch(String contentType, String fileName) {
        if (contentType == null) return false;
        String ct = contentType.toLowerCase(Locale.ROOT);
        if (!ct.contains("text/html") && !ct.contains("application/xhtml")) return false;
        String ext = extensionOf(fileName == null ? "" : fileName);
        return !ext.equals("html") && !ext.equals("htm");
    }

    /** "name.apk" -> "name (1).apk" when taken. */
    public static String dedupe(String name, Set<String> existing) {
        if (existing == null || !existing.contains(name)) return name;
        String ext = extensionOf(name);
        String base = ext.isEmpty() ? name : name.substring(0, name.length() - ext.length() - 1);
        for (int i = 1; i < 1000; i++) {
            String cand = base + " (" + i + ")" + (ext.isEmpty() ? "" : "." + ext);
            if (!existing.contains(cand)) return cand;
        }
        return base + " (" + System.currentTimeMillis() + ")"
                + (ext.isEmpty() ? "" : "." + ext);
    }

    public static String extensionOf(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) return "";
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ext.matches("[a-z0-9]{1,10}") ? ext : "";
    }

    public static String sanitize(String name) {
        if (name == null) return "tep-tai-ve";
        String s = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (s.endsWith(".") || s.endsWith(" ")) s = s.substring(0, s.length() - 1).trim();
        while (s.startsWith(".")) s = s.substring(1).trim();
        return s.isEmpty() ? "tep-tai-ve" : s;
    }

    // ---------- sources ----------

    static String fromContentDisposition(String cd) {
        if (cd == null) return null;
        // filename*=UTF-8''name%20x.apk  (RFC 5987, preferred)
        String lower = cd.toLowerCase(Locale.ROOT);
        int star = lower.indexOf("filename*=");
        if (star >= 0) {
            String v = cd.substring(star + "filename*=".length()).trim();
            int semi = v.indexOf(';');
            if (semi >= 0) v = v.substring(0, semi).trim();
            v = stripQuotes(v);
            int q1 = v.indexOf('\'');
            int q2 = q1 >= 0 ? v.indexOf('\'', q1 + 1) : -1;
            if (q2 >= 0) {
                String charset = v.substring(0, q1);
                String encoded = v.substring(q2 + 1);
                try {
                    return percentDecode(encoded, Charset.forName(charset));
                } catch (Exception e) {
                    return percentDecode(encoded, StandardCharsets.UTF_8);
                }
            }
            return percentDecode(v, StandardCharsets.UTF_8);
        }
        int idx = lower.indexOf("filename=");
        if (idx >= 0) {
            String v = cd.substring(idx + "filename=".length()).trim();
            if (v.startsWith("\"")) {
                int end = v.indexOf('"', 1);
                if (end > 0) return v.substring(1, end);
            }
            int semi = v.indexOf(';');
            if (semi >= 0) v = v.substring(0, semi);
            return percentDecode(stripQuotes(v.trim()), StandardCharsets.UTF_8);
        }
        return null;
    }

    static String fromUrl(String url) {
        if (url == null) return null;
        String s = url;
        int hash = s.indexOf('#');
        if (hash >= 0) s = s.substring(0, hash);
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int slash = s.lastIndexOf('/');
        String seg = slash >= 0 ? s.substring(slash + 1) : s;
        if (seg.isEmpty()) return null;
        return percentDecode(seg, StandardCharsets.UTF_8);
    }

    static String fromSuggested(String suggested, String host) {
        if (suggested == null) return null;
        String s = suggested.trim();
        if (s.isEmpty()) return null;
        // A suggested value with spaces is card text, not a name: keep only a
        // token that ends in a known file extension.
        if (s.contains(" ") || s.contains("\n") || s.contains("\t")) {
            for (String token : s.split("\\s+")) {
                String t = token.replaceAll("^[\\(\\[\"']+|[\\)\\]\",';]+$", "");
                if (KNOWN_EXT.contains(extensionOf(t)) && usable(t, host)) return t;
            }
            return null;
        }
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0) s = s.substring(slash + 1);
        return percentDecode(s, StandardCharsets.UTF_8);
    }

    private static boolean usable(String name, String host) {
        if (name == null) return false;
        String s = name.trim();
        if (s.isEmpty() || s.equals(".") || s.equals("..")) return false;
        String lower = s.toLowerCase(Locale.ROOT);
        if (host != null && lower.equals(host)) return false;
        // "muse.ai" style: single label + TLD, no real file extension.
        String ext = extensionOf(s);
        if (TLD_EXT.contains(ext)) {
            String base = s.substring(0, s.length() - ext.length() - 1);
            if (!base.contains(".") && !base.contains(" ") && !base.contains("-")
                    && !base.contains("_")) return false;
            if (host != null && lower.endsWith(host)) return false;
        }
        return true;
    }

    private static String hostOf(String url) {
        if (url == null) return null;
        int scheme = url.indexOf("://");
        if (scheme < 0) return null;
        String rest = url.substring(scheme + 3);
        int slash = rest.indexOf('/');
        String host = slash >= 0 ? rest.substring(0, slash) : rest;
        int colon = host.indexOf(':');
        if (colon >= 0) host = host.substring(0, colon);
        int at = host.lastIndexOf('@');
        if (at >= 0) host = host.substring(at + 1);
        return host.toLowerCase(Locale.ROOT);
    }

    private static String mimeExtension(String mimeType) {
        if (mimeType == null) return "";
        String m = mimeType.toLowerCase(Locale.ROOT).trim();
        int semi = m.indexOf(';');
        if (semi >= 0) m = m.substring(0, semi).trim();
        String ext = MIME_EXT.get(m);
        return ext == null ? "" : ext;
    }

    private static String stripQuotes(String v) {
        if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
            return v.substring(1, v.length() - 1);
        }
        return v;
    }

    private static String capLength(String name) {
        if (name.length() <= 140) return name;
        String ext = extensionOf(name);
        String base = ext.isEmpty() ? name : name.substring(0, name.length() - ext.length() - 1);
        int keep = 140 - (ext.isEmpty() ? 0 : ext.length() + 1);
        return base.substring(0, Math.max(1, keep)).trim()
                + (ext.isEmpty() ? "" : "." + ext);
    }

    /** Percent-decode without turning '+' into space (path semantics). */
    static String percentDecode(String s, Charset charset) {
        if (s == null || !s.contains("%")) return s;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length()) {
                int hi = Character.digit(s.charAt(i + 1), 16);
                int lo = Character.digit(s.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    bytes.write((hi << 4) + lo);
                    i += 2;
                    continue;
                }
            }
            if (bytes.size() > 0) {
                out.append(new String(bytes.toByteArray(), charset));
                bytes.reset();
            }
            out.append(c);
        }
        if (bytes.size() > 0) out.append(new String(bytes.toByteArray(), charset));
        return out.toString();
    }
}
