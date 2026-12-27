package com.leha.museleha;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Backup = zip of accounts.json + settings.json + accNN-state.json +
 * app_webview_accNN profile directories, excluding every cache directory so
 * the file stays small. Login cookies / local storage / IndexedDB are kept,
 * which is what makes restore work without re-login.
 *
 * Restore extracts to a temp directory and validates fully before anything
 * existing is touched, so a wrong password or corrupt file never wipes data.
 */
public final class Backup {
    private Backup() {}

    /** Directory names that are pure cache and never backed up. */
    private static final Set<String> CACHE_DIRS = new HashSet<>();
    static {
        String[] names = {
                "Cache", "Code Cache", "GPUCache", "CacheStorage", "ScriptCache",
                "blob_storage", "ShaderCache", "GrShaderCache", "GraphiteDawnCache",
                "DawnCache", "DawnGraphiteCache", "DawnWebGPUCache",
                "component_crx_cache", "extensions_crx_cache", "BrowserMetrics",
                "Crashpad", "segmentation_platform", "Variations", "Safe Browsing",
                "CertificateRevocation", "OriginTrials", "MEIPreload", "ZxcvbnData",
                "Crowd Deny", "FileTypePolicies", "OnDeviceHeadSuggestModel",
                "OptimizationHints", "PKIMetadata", "Subresource Filter",
                "TrustTokenKeyCommitments", "hyphen-data", "ThirdPartyModuleList64",
                "FirstPartySetsPreloaded", "PrivacySandboxAttestationsPreloaded"
        };
        for (String n : names) CACHE_DIRS.add(n);
    }

    public static boolean isCacheDir(String name) {
        return CACHE_DIRS.contains(name);
    }

    // ---------- backup ----------

    public static void writeBackupZip(Context ctx, File destZip) throws Exception {
        File filesDir = ctx.getFilesDir();
        File dataDir = ctx.getDataDir();
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(destZip))) {
            zos.setLevel(6);
            // meta.json
            JSONObject meta = new JSONObject();
            meta.put("app", "MuseLEHA");
            meta.put("version", "1.9.16");
            meta.put("containsSessions", true);
            meta.put("warning", "Tệp chứa phiên đăng nhập "
                    + "(cookie/token) của mọi tài khoản — ai có tệp "
                    + "+ mật khẩu đều vào được tài khoản mà không "
                    + "cần đăng nhập lại. Giữ tệp như giữ mật khẩu.");
            meta.put("createdAt", System.currentTimeMillis());
            List<Store.Account> accounts = Store.loadAccounts(ctx);
            int used = 0;
            for (Store.Account a : accounts) if (a.used()) used++;
            meta.put("accountsUsed", used);
            putBytes(zos, "meta.json", meta.toString().getBytes(StandardCharsets.UTF_8));

            putFileIfExists(zos, new File(filesDir, "accounts.json"), "accounts.json");
            putSanitizedProfiles(zos, new File(filesDir, "profiles.json"));
            putSanitizedSettings(zos, new File(filesDir, "settings.json"));
            File avatarFiles = new File(filesDir, "avatars");
            if (avatarFiles.isDirectory()) {
                zipDir(zos, avatarFiles, "avatars");
            }
            putFileIfExists(zos, new File(filesDir, "jobs.json"), "jobs.json");
            putFileIfExists(zos, new File(filesDir, "team.json"), "team.json");
            putFileIfExists(zos, new File(filesDir, "adblock-rules.txt"),
                    "adblock-rules.txt");
            putFileIfExists(zos, new File(filesDir, "media-downloaded.txt"),
                    "media-downloaded.txt");
            File jobFiles = new File(filesDir, "jobs");
            if (jobFiles.isDirectory()) {
                zipDir(zos, jobFiles, "jobs");
            }
            for (int slot = 1; slot <= Store.SLOTS; slot++) {
                String suf = Store.suffix(slot);
                putFileIfExists(zos, new File(filesDir, suf + "-state.json"), suf + "-state.json");
                File profile = new File(dataDir, "app_webview_" + suf);
                if (profile.isDirectory()) {
                    zipDir(zos, profile, "app_webview_" + suf);
                }
            }
        }
    }

    private static void putBytes(ZipOutputStream zos, String name, byte[] data) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(data);
        zos.closeEntry();
    }

    /** Settings without lock secrets: PIN hash/salt never leave the device. */
    private static void putSanitizedSettings(ZipOutputStream zos, File f)
            throws IOException {
        if (!f.isFile()) return;
        JSONObject o = Store.readJson(f);
        if (o == null) return; // unparseable: never risk secrets
        o.remove("pinHash");
        o.remove("pinRecord");
        o.remove("pinSalt");
        o.remove("lockEnabled");
        o.remove("internalNavAt");
        // KeyStore-encrypted auto-backup passphrase: device-bound,
        // useless (and sensitive) in a backup.
        o.remove("autoBackupPassEnc");
        putBytes(zos, "settings.json", o.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Profiles without lock/WireGuard secrets: PIN hash and the
     *  KeyStore-encrypted WireGuard conf never leave the device
     *  (re-set PIN / re-import .conf after restore). */
    private static void putSanitizedProfiles(ZipOutputStream zos, File f)
            throws IOException {
        if (!f.isFile()) return;
        JSONObject o = Store.readJson(f);
        if (o == null) return; // unparseable: never risk secrets
        JSONArray arr = o.optJSONArray("profiles");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject pr = arr.optJSONObject(i);
                if (pr == null) continue;
                pr.remove("pinRecord");
                pr.remove("pinFailures");
                pr.remove("pinLockedUntilMs");
                pr.remove("wireguardEnc");
            }
        }
        putBytes(zos, "profiles.json",
                o.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void putFileIfExists(ZipOutputStream zos, File f, String entry) throws IOException {
        if (!f.isFile()) return;
        zos.putNextEntry(new ZipEntry(entry));
        copy(new FileInputStream(f), zos);
        zos.closeEntry();
    }

    private static void zipDir(ZipOutputStream zos, File dir, String prefix) throws IOException {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            String entry = prefix + "/" + child.getName();
            if (child.isDirectory()) {
                if (isCacheDir(child.getName())) continue;
                zipDir(zos, child, entry);
            } else if (child.isFile()) {
                String n = child.getName();
                if (n.endsWith(".log") || n.equals("LOCK") || n.equals("SingletonLock")
                        || n.equals("SingletonCookie") || n.equals("SingletonSocket")) {
                    continue;
                }
                try {
                    zos.putNextEntry(new ZipEntry(entry));
                    copy(new FileInputStream(child), zos);
                    zos.closeEntry();
                } catch (IOException e) {
                    // A single unreadable/locked file must not fail the whole
                    // backup; skip it (caches/locks are the usual suspects).
                    try { zos.closeEntry(); } catch (Exception ignored) {}
                }
            }
        }
    }

    static void copy(InputStream in, java.io.OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int r;
        try (InputStream src = in) {
            while ((r = src.read(buf)) >= 0) {
                if (r > 0) out.write(buf, 0, r);
            }
        }
    }

    // ---------- restore: inspect + validate ----------

    public static final class Summary {
        public long createdAt;
        public int accountsUsed = -1;
        public final List<Integer> slotsWithProfile = new ArrayList<>();
        public boolean hasAccountsJson;
    }

    /** Entry names allowed in a backup; anything else rejects the file. */
    static boolean isAllowedEntry(String name) {
        if (name == null || name.isEmpty()) return false;
        if (name.contains("..") || name.startsWith("/") || name.contains("\\")) return false;
        if (name.equals("meta.json") || name.equals("accounts.json")
                || name.equals("settings.json") || name.equals("jobs.json")
                || name.equals("library.json") || name.equals("team.json")
                || name.equals("profiles.json")
                || name.equals("adblock-rules.txt")
                || name.equals("media-downloaded.txt")
                || name.equals("tabs.json")) return true;
        if (name.startsWith("jobs/") && name.length() > 5) return true;
        if (name.startsWith("library/") && name.length() > 8) return true;
        if (name.startsWith("avatars/") && name.length() > 8
                && name.endsWith(".jpg")) return true;
        if (name.startsWith("tab-avatars/") && name.length() > 12
                && name.endsWith(".jpg")) return true;
        for (int slot = 1; slot <= Store.SLOTS; slot++) {
            String suf = Store.suffix(slot);
            if (name.equals(suf + "-state.json")) return true;
            if (name.startsWith("app_webview_" + suf + "/")) return true;
        }
        return false;
    }

    /**
     * Extract zipFile into destDir (which is wiped first), enforcing the
     * allow-list and a canonical-path traversal guard. Returns the summary.
     * Throws on any invalid/corrupt content; nothing outside destDir touched.
     */
    public static Summary extractAndValidate(File zipFile, File destDir) throws Exception {
        deleteRecursively(destDir);
        if (!destDir.mkdirs() && !destDir.isDirectory()) {
            throw new IOException("Không tạo được thư mục tạm");
        }
        Summary sum = new Summary();
        String destCanonical = destDir.getCanonicalPath();
        boolean anyEntry = false;
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            byte[] buf = new byte[64 * 1024];
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (!isAllowedEntry(name)) {
                    throw new IOException("Tệp sao lưu chứa mục không hợp lệ: " + name);
                }
                anyEntry = true;
                File out = new File(destDir, name);
                String outCanonical = out.getCanonicalPath();
                if (!outCanonical.startsWith(destCanonical + File.separator)
                        && !outCanonical.equals(destCanonical)) {
                    throw new IOException("Đường dẫn không hợp lệ trong tệp sao lưu");
                }
                if (entry.isDirectory()) {
                    out.mkdirs();
                } else {
                    File parent = out.getParentFile();
                    if (parent != null) parent.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        int r;
                        while ((r = zis.read(buf)) >= 0) {
                            if (r > 0) fos.write(buf, 0, r);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
        if (!anyEntry) throw new IOException("Tệp sao lưu trống hoặc không phải định dạng MuseLEHA");

        File meta = new File(destDir, "meta.json");
        if (meta.isFile()) {
            JSONObject o = Store.readJson(meta);
            if (o != null) {
                sum.createdAt = o.optLong("createdAt", 0);
                sum.accountsUsed = o.optInt("accountsUsed", -1);
            }
        }
        File accounts = new File(destDir, "accounts.json");
        sum.hasAccountsJson = accounts.isFile();
        if (sum.accountsUsed < 0 && sum.hasAccountsJson) {
            JSONObject o = Store.readJson(accounts);
            JSONArray arr = o != null ? o.optJSONArray("slots") : null;
            int used = 0;
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject s = arr.optJSONObject(i);
                    if (s != null && !s.optString("name", "").trim().isEmpty()) used++;
                }
            }
            sum.accountsUsed = used;
        }
        for (int slot = 1; slot <= Store.SLOTS; slot++) {
            if (new File(destDir, "app_webview_" + Store.suffix(slot)).isDirectory()) {
                sum.slotsWithProfile.add(slot);
            }
        }
        if (!sum.hasAccountsJson && sum.slotsWithProfile.isEmpty()) {
            throw new IOException("Tệp không chứa dữ liệu tài khoản MuseLEHA");
        }
        return sum;
    }

    /**
     * Replace current data with the validated extraction. Caller must have
     * closed all account processes first.
     */
    public static void applyRestore(Context ctx, File extractedDir) throws Exception {
        File filesDir = ctx.getFilesDir();
        File dataDir = ctx.getDataDir();
        // Remove existing profiles + config.
        for (int slot = 1; slot <= Store.SLOTS; slot++) {
            deleteRecursively(new File(dataDir, "app_webview_" + Store.suffix(slot)));
            new File(filesDir, Store.suffix(slot) + "-state.json").delete();
        }
        new File(filesDir, "accounts.json").delete();
        new File(filesDir, "profiles.json").delete();
        new File(filesDir, "settings.json").delete();
        new File(filesDir, "jobs.json").delete();
        deleteRecursively(new File(filesDir, "jobs"));
        deleteRecursively(new File(filesDir, "avatars"));
        // Legacy tabs.json/tab-avatars (<=1.6.0) are ignored, not deleted:
        // 1 account = 1 Muse now, accounts/logins are what restore.
        new File(filesDir, "open-order.json").delete();
        // Copy validated data in.
        copyIfExists(new File(extractedDir, "accounts.json"), new File(filesDir, "accounts.json"));
        copyIfExists(new File(extractedDir, "profiles.json"), new File(filesDir, "profiles.json"));
        copyIfExists(new File(extractedDir, "settings.json"), new File(filesDir, "settings.json"));
        copyIfExists(new File(extractedDir, "jobs.json"), new File(filesDir, "jobs.json"));
        // Legacy library.json/library in old backups: allowed, ignored (1.8.16).
        copyIfExists(new File(extractedDir, "team.json"), new File(filesDir, "team.json"));
        copyIfExists(new File(extractedDir, "adblock-rules.txt"),
                new File(filesDir, "adblock-rules.txt"));
        copyIfExists(new File(extractedDir, "media-downloaded.txt"),
                new File(filesDir, "media-downloaded.txt"));
        File srcJobFiles = new File(extractedDir, "jobs");
        if (srcJobFiles.isDirectory()) {
            copyDir(srcJobFiles, new File(filesDir, "jobs"));
        }
        // Legacy tabs.json/tab-avatars in an old backup: allowed above,
        // deliberately not copied (ignored).
        File srcAvatars = new File(extractedDir, "avatars");
        if (srcAvatars.isDirectory()) {
            copyDir(srcAvatars, new File(filesDir, "avatars"));
        }
        for (int slot = 1; slot <= Store.SLOTS; slot++) {
            String suf = Store.suffix(slot);
            copyIfExists(new File(extractedDir, suf + "-state.json"),
                    new File(filesDir, suf + "-state.json"));
            File srcProfile = new File(extractedDir, "app_webview_" + suf);
            if (srcProfile.isDirectory()) {
                copyDir(srcProfile, new File(dataDir, "app_webview_" + suf));
            }
        }
    }

    private static void copyIfExists(File src, File dst) throws IOException {
        if (!src.isFile()) return;
        try (FileOutputStream out = new FileOutputStream(dst)) {
            copy(new FileInputStream(src), out);
        }
    }

    private static void copyDir(File src, File dst) throws IOException {
        if (!dst.mkdirs() && !dst.isDirectory()) throw new IOException("Không tạo được " + dst);
        File[] children = src.listFiles();
        if (children == null) return;
        for (File child : children) {
            File target = new File(dst, child.getName());
            if (child.isDirectory()) copyDir(child, target);
            else copyIfExists(child, target);
        }
    }

    // ---------- misc file helpers ----------

    public static void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) for (File c : children) deleteRecursively(c);
        }
        f.delete();
    }

    public static long dirSize(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long total = 0;
        File[] children = f.listFiles();
        if (children != null) for (File c : children) total += dirSize(c);
        return total;
    }

    /** Delete only cache directories inside every slot profile. */
    public static void clearAllCaches(Context ctx) {
        for (int slot = 1; slot <= Store.SLOTS; slot++) {
            clearCachesIn(Store.profileDir(ctx, slot));
        }
    }

    private static void clearCachesIn(File dir) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                if (isCacheDir(child.getName())) deleteRecursively(child);
                else clearCachesIn(child);
            }
        }
    }

    public static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.0f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / 1048576.0);
        return String.format("%.2f GB", bytes / 1073741824.0);
    }
}
