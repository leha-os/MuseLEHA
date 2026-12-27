package com.leha.museleha;

import android.content.Context;
import android.app.ActivityOptions;
import android.content.Intent;
import android.graphics.Rect;
import android.util.DisplayMetrics;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * File-based storage shared between the main process and the 15 account
 * processes. SharedPreferences is not multi-process safe, so everything lives
 * in small JSON files under filesDir, written atomically (tmp + rename).
 *   accounts.json      - account names/colours/automation settings
 *   settings.json      - written by main process (warm limit)
 *   open-order.json    - order accounts were opened (warm-limit eviction)
 *   accNN-state.json   - written by account process NN (lastUrl/title/time)
 */
public final class Store {
    public static final int SLOTS = 15;
    public static final String HOME_URL = "https://muse.ai/";
    public static final String ACTION_CLOSE_SLOT = "com.leha.museleha.CLOSE_SLOT";
    public static final String ACTION_CLOSE_ALL = "com.leha.museleha.CLOSE_ALL";
    public static final String EXTRA_SLOT = "slot";
    public static final String EXTRA_FORCE = "force";

    public static final int[] PALETTE = {
            0xFF0E7C86, 0xFF1565C0, 0xFF6A1B9A, 0xFFAD1457, 0xFFC62828,
            0xFFEF6C00, 0xFFF9A825, 0xFF558B2F, 0xFF2E7D32, 0xFF00838F,
            0xFF283593, 0xFF4527A0, 0xFF7B1FA2, 0xFF00695C, 0xFF4E342E
    };
    public static final String[] PALETTE_NAMES = {
            "Ngọc", "Xanh dương", "Tím", "Hồng đậm", "Đỏ",
            "Cam", "Vàng", "Xanh lá nhạt", "Xanh lá", "Xanh biển",
            "Chàm", "Tím đậm", "Tím hồng", "Lục bảo", "Nâu"
    };

    private Store() {}
    // 1.8.13 perf: in-process caches keyed by file mtime+length.
    // Strip rebuilds read every account/state; disk+JSON each time
    // was switch lag. Callers get copies, cache stays pristine.
    private static List<Account> accountsCache;
    private static long accountsCacheKey = -1;
    private static final java.util.Map<Integer, State> stateCache =
            new java.util.HashMap<>();
    private static final java.util.Map<Integer, Long> stateCacheKey =
            new java.util.HashMap<>();
    private static JSONObject settingsCache;
    private static long settingsCacheKey = -2;
    private static long fileKey(File f) {
        return f.isFile() ? f.lastModified() * 1000003L + f.length() : -1L;
    }
    private static Account copyAccount(Account a) {
        Account c = new Account();
        c.slot=a.slot;c.name=a.name;c.color=a.color;c.createdAt=a.createdAt;
        c.autoDownload=a.autoDownload;c.dlTypes=a.dlTypes;
        c.dlOnlyNew=a.dlOnlyNew;c.approveMode=a.approveMode;
        c.keepAlive=a.keepAlive;c.silentApprove=a.silentApprove;
        c.app=a.app;c.note=a.note;c.pinned=a.pinned;c.sortOrder=a.sortOrder;c.off=a.off;c.sleepMode=a.sleepMode;
        c.sandboxUaPreset=a.sandboxUaPreset;c.desktopSite=a.desktopSite;
        c.proxyEnabled=a.proxyEnabled;c.proxyType=a.proxyType;
        c.proxyHost=a.proxyHost;c.proxyPort=a.proxyPort;
        c.proxyUser=a.proxyUser;c.proxyPassword=a.proxyPassword;
        c.proxyPasswordEnc=a.proxyPasswordEnc;
        c.blockThirdPartyCookies=a.blockThirdPartyCookies;
        c.doNotTrack=a.doNotTrack;c.sandboxTimezone=a.sandboxTimezone;
        c.adBlock=a.adBlock;c.adBlockAllowlist=a.adBlockAllowlist;c.adBlockUpdateUrl=a.adBlockUpdateUrl;c.darkPages=a.darkPages;
        c.noImages=a.noImages;c.unlockCopy=a.unlockCopy;
        c.profileId=a.profileId;c.sandboxOverride=a.sandboxOverride;
        return c;
    }

    public static String suffix(int slot) {
        return String.format("acc%02d", slot);
    }

    /** WebView profile directory for a slot: <dataDir>/app_webview_accNN */
    public static File profileDir(Context ctx, int slot) {
        return new File(ctx.getDataDir(), "app_webview_" + suffix(slot));
    }

    public static Class<?> activityClass(int slot) {
        try {
            return Class.forName("com.leha.museleha.Acc" + String.format("%02d", slot) + "Activity");
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("slot " + slot, e);
        }
    }

    // ---------- generic JSON file IO ----------

    private static File file(Context ctx, String name) {
        return new File(ctx.getFilesDir(), name);
    }

    private static JSONObject readJsonFile(File f) {
        try {
            if (!f.isFile()) return null;
            byte[] buf = new byte[(int) Math.min(f.length(), 1 << 20)];
            int n = 0;
            try (FileInputStream in = new FileInputStream(f)) {
                int r;
                while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
            }
            return new JSONObject(new String(buf, 0, n, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    /** 1.8.9 recovery: main file, else .bak snapshot, else .tmp
     *  left by a crash mid-write. Accounts/state are never lost to
     *  one truncated write. */
    static JSONObject readJson(File f) {
        JSONObject o = readJsonFile(f);
        if (o != null) return o;
        o = readJsonFile(new File(f.getParentFile(), f.getName() + ".bak"));
        if (o != null) return o;
        return readJsonFile(new File(f.getParentFile(), f.getName() + ".tmp"));
    }

    private static void snapshotBak(File f) {
        try {
            if (readJsonFile(f) == null) return;
            File bak = new File(f.getParentFile(), f.getName() + ".bak");
            try (FileInputStream in = new FileInputStream(f);
                 FileOutputStream out = new FileOutputStream(bak)) {
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.getFD().sync();
            }
        } catch (Exception ignored) {}
    }

    /** Non-critical state: no fsync (fsync on every resume/pause janked). */
    static void writeJsonFast(File f, JSONObject obj) {
        try {
            File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(obj.toString().getBytes(StandardCharsets.UTF_8));
            }
            // 1.8.15: NO snapshotBak here. It read+copied+fsynced on
            // every saveState (SPA history, pause, page-finish) on the
            // main thread = switch/return jank. .bak recovery still
            // exists from critical writeJson (accounts) writes.
            if (!tmp.renameTo(f)) {
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(obj.toString().getBytes(StandardCharsets.UTF_8));
                }
                tmp.delete();
            }
        } catch (Exception ignored) {
        }
    }

    static void writeJson(File f, JSONObject obj) {
        try {
            File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(obj.toString().getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            snapshotBak(f);
            if (!tmp.renameTo(f)) {
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(obj.toString().getBytes(StandardCharsets.UTF_8));
                }
                tmp.delete();
            }
        } catch (Exception ignored) {
        }
    }

    // ---------- accounts ----------

    public static final class Account {
        public int slot;
        public String name = "";
        public int color;
        public long createdAt;
        // Per-account automation settings (editable per slot).
        public boolean autoDownload = true;
        public int dlTypes = 15; // bitmask: 1 doc, 2 image, 4 video, 8 audio
        public boolean dlOnlyNew = true;
        public int approveMode = 0; // 0 off (default), 1 except payment, 2 all
        public boolean keepAlive = false;
        public boolean silentApprove = false; // hide prompt before auto-click
        public String app = "muse";
        public String note = "";   // shown only in edit/settings; dot on avatar
        public boolean pinned = false; // priority accounts first in the strip
        // 1.9.7 Off: hidden from strip + all background activity
        // paused (token/auto/keep-alive/jobs), login/profile kept
        // exactly as-is for next week. Never logs out.
        public boolean off = false;
        // 1.9.11 Ngủ đông: 0 awake, 1 hibernate visible-gray,
        // 2 hibernate hidden. off stays derived (mode != 0) so
        // every background gate keeps working; legacy off=true
        // migrates to hidden (2). Login/session always kept.
        public int sleepMode = 0;
        public boolean sleeping() { return sleepMode != 0; }
        public boolean graySleep() { return sleepMode == 1; }
        public boolean hiddenSleep() { return sleepMode == 2; }
        public void setSleepMode(int mode) {
            sleepMode = (mode == 1 || mode == 2) ? mode : 0;
            off = sleepMode != 0;
        }
        public String sleepLabel() {
            return sleepMode == 1 ? "Ngủ đông hiện xám"
                    : sleepMode == 2 ? "Ngủ đông ẩn" : "Đang thức";
        }
        public int sortOrder = 0; // user drag order in the strip (0 = slot)
        // 1.9.12 per-profile sandbox (see Sandbox.java). Every field
        // is per slot; defaults preserve pre-1.9.12 behaviour, so an
        // old accounts.json without these keys loads unchanged.
        public int sandboxUaPreset = Sandbox.UA_DEFAULT;
        public boolean desktopSite = false;
        public boolean proxyEnabled = false;
        public String proxyType = "http";
        public String proxyHost = "";
        public int proxyPort = 0;
        public String proxyUser = "";
        /** Plain password, memory only. Never written to disk:
         *  saveAccounts stores proxyPasswordEnc (AndroidKeyStore
         *  AES-GCM, see SandboxSecrets). Whoever edits the plain
         *  password must clear proxyPasswordEnc so it re-encrypts. */
        public String proxyPassword = "";
        public String proxyPasswordEnc = "";
        public boolean blockThirdPartyCookies = false;
        public boolean doNotTrack = false;
        public String sandboxTimezone = ""; // "" = device timezone
        public boolean adBlock = false;
        public String adBlockAllowlist = "";
        public String adBlockUpdateUrl = "";
        public boolean darkPages = false;
        public boolean noImages = false;
        public boolean unlockCopy = false;
        // Legacy profile fields (pre-1.9.16): kept on disk for
        // migration/backup compat; phone UI is flat and every
        // account carries its own sandbox config.
        public String profileId = Profiles.DEFAULT_ID;
        public boolean sandboxOverride = false;

        /** This account's OWN sandbox fields (override values). */
        public Sandbox.Config sandboxConfig() {
            Sandbox.Config c = new Sandbox.Config();
            c.uaPreset = sandboxUaPreset;
            c.desktopSite = desktopSite;
            c.proxyEnabled = proxyEnabled;
            c.proxyType = proxyType;
            c.proxyHost = proxyHost;
            c.proxyPort = proxyPort;
            c.proxyUser = proxyUser;
            c.proxyPassword = proxyPassword;
            c.blockThirdPartyCookies = blockThirdPartyCookies;
            c.doNotTrack = doNotTrack;
            c.timezoneId = sandboxTimezone;
            c.adBlock = adBlock;
            c.adBlockAllowlist = adBlockAllowlist;
            c.adBlockUpdateUrl = adBlockUpdateUrl;
            c.darkPages = darkPages;
            c.noImages = noImages;
            c.unlockCopy = unlockCopy;
            return c;
        }

        public boolean hasNote() { return note != null && !note.trim().isEmpty(); }

        public boolean used() { return name != null && !name.trim().isEmpty(); }

        public String displayName() {
            return used() ? name.trim() : "Muse " + slot;
        }

        public String initial() {
            String n = displayName().trim();
            return n.isEmpty() ? String.valueOf(slot) : n.substring(0, 1).toUpperCase();
        }
    }

    public static List<Account> loadAccounts(Context ctx) {
        long key = fileKey(file(ctx, "accounts.json"));
        if (accountsCache != null && key == accountsCacheKey) {
            List<Account> copy = new ArrayList<>();
            for (Account a : accountsCache) copy.add(copyAccount(a));
            return copy;
        }
        List<Account> list = new ArrayList<>();
        JSONObject root = readJson(file(ctx, "accounts.json"));
        JSONArray arr = root != null ? root.optJSONArray("slots") : null;
        for (int i = 1; i <= SLOTS; i++) {
            Account a = new Account();
            a.slot = i;
            a.color = PALETTE[(i - 1) % PALETTE.length];
            if (arr != null) {
                for (int j = 0; j < arr.length(); j++) {
                    JSONObject o = arr.optJSONObject(j);
                    if (o != null && o.optInt("slot") == i) {
                        a.name = o.optString("name", "");
                        a.color = o.optInt("color", a.color);
                        a.createdAt = o.optLong("createdAt", 0);
                        a.autoDownload = o.optBoolean("autoDownload", true);
                        a.dlTypes = o.optInt("dlTypes", 15);
                        a.dlOnlyNew = o.optBoolean("dlOnlyNew", true);
                        a.approveMode = o.has("approveMode")
                                ? o.optInt("approveMode", 0) : 0;
                        a.keepAlive = o.optBoolean("keepAlive", false);
                        a.silentApprove = o.has("silentApprove")
                                && o.optBoolean("silentApprove", false);
                        a.app = "muse"; // 1.8.16 Muse-only: legacy app field ignored
                        a.note = o.optString("note", "");
                        a.pinned = o.optBoolean("pinned", false);
                        a.off = o.optBoolean("off", false);
                        // Migrate legacy Off -> hibernate-hidden.
                        a.setSleepMode(o.has("sleepMode")
                                ? o.optInt("sleepMode", 0)
                                : (a.off ? 2 : 0));
                        a.sortOrder = o.optInt("sortOrder", i);
                        a.sandboxUaPreset = Sandbox.normalizeUaPreset(
                                o.optInt(Sandbox.KEY_UA_PRESET,
                                        Sandbox.UA_DEFAULT));
                        a.desktopSite = o.optBoolean(
                                Sandbox.KEY_DESKTOP_SITE, false);
                        a.proxyEnabled = o.optBoolean(
                                Sandbox.KEY_PROXY_ENABLED, false);
                        a.proxyType = Sandbox.normalizeProxyType(
                                o.optString(Sandbox.KEY_PROXY_TYPE, "http"));
                        a.proxyHost = o.optString(Sandbox.KEY_PROXY_HOST, "");
                        a.proxyPort = o.optInt(Sandbox.KEY_PROXY_PORT, 0);
                        a.proxyUser = o.optString(Sandbox.KEY_PROXY_USER, "");
                        a.proxyPasswordEnc = o.optString(
                                Sandbox.KEY_PROXY_PASSWORD_ENC, "");
                        a.proxyPassword = SandboxSecrets.decrypt(
                                a.proxyPasswordEnc);
                        a.blockThirdPartyCookies = o.optBoolean(
                                Sandbox.KEY_BLOCK_3P_COOKIES, false);
                        a.doNotTrack = o.optBoolean(
                                Sandbox.KEY_DO_NOT_TRACK, false);
                        String tz = o.optString(Sandbox.KEY_TIMEZONE, "");
                        a.sandboxTimezone = Sandbox.isValidTimezone(tz)
                                ? tz : "";
                        a.adBlock = o.optBoolean(Sandbox.KEY_AD_BLOCK, false);
                        a.adBlockAllowlist = o.optString(
                                Sandbox.KEY_AD_ALLOWLIST, "");
                        a.adBlockUpdateUrl = o.optString(
                                Sandbox.KEY_AD_UPDATE_URL, "");
                        a.darkPages = o.optBoolean(
                                Sandbox.KEY_DARK_PAGES, false);
                        a.noImages = o.optBoolean(Sandbox.KEY_NO_IMAGES, false);
                        a.unlockCopy = o.optBoolean(
                                Sandbox.KEY_UNLOCK_COPY, false);
                        a.profileId = o.optString("profileId",
                                Profiles.DEFAULT_ID);
                        // Migration: legacy custom sandbox -> Riêng
                        // (effective unchanged); flat migration pins it.
                        a.sandboxOverride = Profiles.legacyOverride(
                                a.sandboxConfig(),
                                o.has("sandboxOverride")
                                        ? o.optBoolean(
                                                "sandboxOverride", false)
                                        : null);
                        // Legacy fields from older versions are ignored:
                        // 1 account = 1 Muse, accounts/logins untouched.
                        break;
                    }
                }
            }
            list.add(a);
        }
        accountsCache = new ArrayList<>();
        for (Account a : list) accountsCache.add(copyAccount(a));
        accountsCacheKey = key;
        return list;
    }

    public static Account loadAccount(Context ctx, int slot) {
        return loadAccounts(ctx).get(slot - 1);
    }

    public static void saveAccounts(Context ctx, List<Account> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Account a : list) {
                JSONObject o = new JSONObject();
                o.put("slot", a.slot);
                o.put("name", a.name == null ? "" : a.name);
                o.put("color", a.color);
                o.put("createdAt", a.createdAt);
                o.put("autoDownload", a.autoDownload);
                o.put("dlTypes", a.dlTypes);
                o.put("dlOnlyNew", a.dlOnlyNew);
                o.put("approveMode", a.approveMode);
                o.put("keepAlive", a.keepAlive);
                o.put("silentApprove", a.silentApprove);
                o.put("app", "muse");
                o.put("note", a.note == null ? "" : a.note);
                o.put("pinned", a.pinned);
                o.put("off", a.off);
                o.put("sleepMode", a.sleepMode);
                o.put("sortOrder", a.sortOrder == 0 ? a.slot : a.sortOrder);
                o.put(Sandbox.KEY_UA_PRESET,
                        Sandbox.normalizeUaPreset(a.sandboxUaPreset));
                o.put(Sandbox.KEY_DESKTOP_SITE, a.desktopSite);
                o.put(Sandbox.KEY_PROXY_ENABLED, a.proxyEnabled);
                o.put(Sandbox.KEY_PROXY_TYPE,
                        Sandbox.normalizeProxyType(a.proxyType));
                o.put(Sandbox.KEY_PROXY_HOST,
                        a.proxyHost == null ? "" : a.proxyHost.trim());
                o.put(Sandbox.KEY_PROXY_PORT, a.proxyPort);
                o.put(Sandbox.KEY_PROXY_USER,
                        a.proxyUser == null ? "" : a.proxyUser.trim());
                // Password: encrypted form only, never plain text.
                // Reuse the loaded ciphertext when the password was
                // not edited (editors clear proxyPasswordEnc).
                String enc = a.proxyPasswordEnc;
                if (enc == null || enc.isEmpty()) {
                    enc = SandboxSecrets.encrypt(a.proxyPassword);
                    a.proxyPasswordEnc = enc;
                }
                // Empty plain + non-empty enc means the ciphertext
                // could not be decrypted on this device (restored
                // backup): preserve it instead of silently wiping.
                // Explicit clears (proxy dialog/clone/reset) set
                // proxyPasswordEnc="" themselves.
                o.put(Sandbox.KEY_PROXY_PASSWORD_ENC, enc);
                o.put(Sandbox.KEY_BLOCK_3P_COOKIES,
                        a.blockThirdPartyCookies);
                o.put(Sandbox.KEY_DO_NOT_TRACK, a.doNotTrack);
                o.put(Sandbox.KEY_TIMEZONE,
                        a.sandboxTimezone == null ? "" : a.sandboxTimezone);
                o.put(Sandbox.KEY_AD_BLOCK, a.adBlock);
                o.put(Sandbox.KEY_AD_ALLOWLIST,
                        a.adBlockAllowlist == null ? ""
                                : a.adBlockAllowlist);
                o.put(Sandbox.KEY_AD_UPDATE_URL,
                        a.adBlockUpdateUrl == null ? ""
                                : a.adBlockUpdateUrl);
                o.put(Sandbox.KEY_DARK_PAGES, a.darkPages);
                o.put(Sandbox.KEY_NO_IMAGES, a.noImages);
                o.put(Sandbox.KEY_UNLOCK_COPY, a.unlockCopy);
                o.put("profileId", a.profileId == null
                        ? Profiles.DEFAULT_ID : a.profileId);
                o.put("sandboxOverride", a.sandboxOverride);
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("slots", arr);
            writeJson(file(ctx, "accounts.json"), root);
        } catch (Exception ignored) {
        }
    }

    /** Reset a slot to a brand-new empty account (delete account):
     *  no name/login settings/note; the slot is free for +Thêm reuse. */
    public static void resetAccount(Account a) {
        a.name = "";
        a.color = PALETTE[(a.slot - 1) % PALETTE.length];
        a.createdAt = 0;
        a.autoDownload = true;
        a.dlTypes = 15;
        a.dlOnlyNew = true;
        a.approveMode = 0;
        a.keepAlive = false;
        a.silentApprove = false;
        a.app = "muse";
        a.note = "";
        a.pinned = false;
        a.off = false;
        a.sleepMode = 0;
        a.sortOrder = a.slot;
        a.sandboxUaPreset = Sandbox.UA_DEFAULT;
        a.desktopSite = false;
        a.proxyEnabled = false;
        a.proxyType = "http";
        a.proxyHost = "";
        a.proxyPort = 0;
        a.proxyUser = "";
        a.proxyPassword = "";
        a.proxyPasswordEnc = "";
        a.blockThirdPartyCookies = false;
        a.doNotTrack = false;
        a.sandboxTimezone = "";
        a.adBlock = false;
        a.adBlockAllowlist = "";
        a.adBlockUpdateUrl = "";
        a.darkPages = false;
        a.noImages = false;
        a.unlockCopy = false;
        a.profileId = Profiles.DEFAULT_ID;
        a.sandboxOverride = true;
    }

    public static void saveAccount(Context ctx, Account updated) {
        List<Account> list = loadAccounts(ctx);
        list.set(updated.slot - 1, updated);
        saveAccounts(ctx, list);
    }

    /** Accounts in the user's drag order (sortOrder, slot tiebreak). */
    public static List<Account> orderedAccounts(Context ctx) {
        List<Account> all = loadAccounts(ctx);
        java.util.Collections.sort(all, (x, y) -> {
            int xo = x.sortOrder == 0 ? x.slot : x.sortOrder;
            int yo = y.sortOrder == 0 ? y.slot : y.sortOrder;
            return xo != yo ? Integer.compare(xo, yo)
                    : Integer.compare(x.slot, y.slot);
        });
        return all;
    }

    /** Persist a new strip order for the visible slots; hidden slots
     *  keep their relative place after them. */
    public static void reorderAccounts(Context ctx, List<Integer> visible) {
        List<Account> all = loadAccounts(ctx);
        java.util.Map<Integer, Account> bySlot = new java.util.HashMap<>();
        for (Account a : all) bySlot.put(a.slot, a);
        int order = 1;
        for (int slot : visible) {
            Account a = bySlot.get(slot);
            if (a != null) a.sortOrder = order++;
        }
        for (Account a : orderedAccounts(ctx)) {
            if (!visible.contains(a.slot)) bySlot.get(a.slot).sortOrder = order++;
        }
        saveAccounts(ctx, all);
    }

    /** Accessibility/edit move: swap with neighbour in strip order. */
    public static boolean moveAccount(Context ctx, int slot, int dir) {
        List<Integer> visible = new ArrayList<>();
        for (Account a : orderedAccounts(ctx)) {
            if (a.used()) visible.add(a.slot);
        }
        int i = visible.indexOf(slot);
        int j = i + dir;
        if (i < 0 || j < 0 || j >= visible.size()) return false;
        java.util.Collections.swap(visible, i, j);
        reorderAccounts(ctx, visible);
        return true;
    }

    public static String normalizeUrl(String raw) {
        if (raw == null) return HOME_URL;
        String u = raw.trim();
        if (u.isEmpty()) return HOME_URL;
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
        return u;
    }

    /** Muse-only (1.8.16): every account is a Muse account. */
    public static String appHome(String app) { return HOME_URL; }
    public static String appName(String app) { return "Muse"; }
    /** Removed-app homes must not reopen after upgrade. */
    static boolean isRemovedAppUrl(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(java.util.Locale.ROOT);
        return u.contains("://gemini.google.com") || u.contains("://www.meta.ai")
                || u.contains("://meta.ai") || u.contains("://chatgpt.com")
                || u.contains("://chat.openai.com");
    }
    public static String homeUrlForSlot(Context ctx, int slot) {
        State state = loadState(ctx, slot);
        if (state.lastUrl != null && state.lastUrl.startsWith("http")
                && !isRemovedAppUrl(state.lastUrl)) {
            return state.lastUrl;
        }
        return HOME_URL;
    }

    /** Custom avatar photo for a slot: files/avatars/accNN.jpg (may not exist). */
    public static File avatarFile(Context ctx, int slot) {
        return new File(new File(ctx.getFilesDir(), "avatars"), suffix(slot) + ".jpg");
    }

    public static boolean hasAvatar(Context ctx, int slot) {
        File f = avatarFile(ctx, slot);
        return f.isFile() && f.length() > 0;
    }

    /** Diacritic-insensitive lowercase, for account search. */
    public static String fold(String text) {
        if (text == null) return "";
        String n = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}+", "").replace('\u0111', 'd').replace('\u0110', 'D')
                .toLowerCase(java.util.Locale.ROOT);
    }

    // ---------- legacy profiles.json (PIN/WireGuard record +
    // pre-1.9.16 sandbox inheritance source for migration) ----------

    private static JSONObject sandboxToJson(Sandbox.Config c,
                                            String passwordEnc) {
        JSONObject o = new JSONObject();
        try {
            o.put(Sandbox.KEY_UA_PRESET,
                    Sandbox.normalizeUaPreset(c.uaPreset));
            o.put(Sandbox.KEY_DESKTOP_SITE, c.desktopSite);
            o.put(Sandbox.KEY_PROXY_ENABLED, c.proxyEnabled);
            o.put(Sandbox.KEY_PROXY_TYPE,
                    Sandbox.normalizeProxyType(c.proxyType));
            o.put(Sandbox.KEY_PROXY_HOST,
                    c.proxyHost == null ? "" : c.proxyHost.trim());
            o.put(Sandbox.KEY_PROXY_PORT, c.proxyPort);
            o.put(Sandbox.KEY_PROXY_USER,
                    c.proxyUser == null ? "" : c.proxyUser.trim());
            // Encrypted only, never plain (same rule as accounts).
            String enc = passwordEnc;
            if (enc == null || enc.isEmpty()) {
                enc = SandboxSecrets.encrypt(c.proxyPassword);
            }
            o.put(Sandbox.KEY_PROXY_PASSWORD_ENC, enc);
            o.put(Sandbox.KEY_BLOCK_3P_COOKIES,
                    c.blockThirdPartyCookies);
            o.put(Sandbox.KEY_DO_NOT_TRACK, c.doNotTrack);
            o.put(Sandbox.KEY_TIMEZONE,
                    c.timezoneId == null ? "" : c.timezoneId);
            o.put(Sandbox.KEY_AD_BLOCK, c.adBlock);
            o.put(Sandbox.KEY_AD_ALLOWLIST,
                    c.adBlockAllowlist == null ? "" : c.adBlockAllowlist);
            o.put(Sandbox.KEY_AD_UPDATE_URL,
                    c.adBlockUpdateUrl == null ? "" : c.adBlockUpdateUrl);
            o.put(Sandbox.KEY_DARK_PAGES, c.darkPages);
            o.put(Sandbox.KEY_NO_IMAGES, c.noImages);
            o.put(Sandbox.KEY_UNLOCK_COPY, c.unlockCopy);
        } catch (Exception ignored) {}
        return o;
    }

    private static Sandbox.Config sandboxFromJson(JSONObject o) {
        Sandbox.Config c = new Sandbox.Config();
        if (o == null) return c;
        c.uaPreset = Sandbox.normalizeUaPreset(
                o.optInt(Sandbox.KEY_UA_PRESET, Sandbox.UA_DEFAULT));
        c.desktopSite = o.optBoolean(Sandbox.KEY_DESKTOP_SITE, false);
        c.proxyEnabled = o.optBoolean(Sandbox.KEY_PROXY_ENABLED, false);
        c.proxyType = Sandbox.normalizeProxyType(
                o.optString(Sandbox.KEY_PROXY_TYPE, "http"));
        c.proxyHost = o.optString(Sandbox.KEY_PROXY_HOST, "");
        c.proxyPort = o.optInt(Sandbox.KEY_PROXY_PORT, 0);
        c.proxyUser = o.optString(Sandbox.KEY_PROXY_USER, "");
        c.proxyPassword = SandboxSecrets.decrypt(
                o.optString(Sandbox.KEY_PROXY_PASSWORD_ENC, ""));
        c.blockThirdPartyCookies = o.optBoolean(
                Sandbox.KEY_BLOCK_3P_COOKIES, false);
        c.doNotTrack = o.optBoolean(Sandbox.KEY_DO_NOT_TRACK, false);
        String tz = o.optString(Sandbox.KEY_TIMEZONE, "");
        c.timezoneId = Sandbox.isValidTimezone(tz) ? tz : "";
        c.adBlock = o.optBoolean(Sandbox.KEY_AD_BLOCK, false);
        c.adBlockAllowlist = o.optString(Sandbox.KEY_AD_ALLOWLIST, "");
        c.adBlockUpdateUrl = o.optString(Sandbox.KEY_AD_UPDATE_URL, "");
        c.darkPages = o.optBoolean(Sandbox.KEY_DARK_PAGES, false);
        c.noImages = o.optBoolean(Sandbox.KEY_NO_IMAGES, false);
        c.unlockCopy = o.optBoolean(Sandbox.KEY_UNLOCK_COPY, false);
        return c;
    }

    public static List<Profiles.Profile> loadProfiles(Context ctx) {
        List<Profiles.Profile> list = new ArrayList<>();
        JSONObject root = readJson(file(ctx, "profiles.json"));
        JSONArray arr = root != null ? root.optJSONArray("profiles")
                : null;
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Profiles.Profile pr = new Profiles.Profile(
                        o.optString("id", Profiles.DEFAULT_ID),
                        o.optString("name", ""));
                JSONObject sb = o.optJSONObject("sandbox");
                pr.sandbox = sandboxFromJson(sb);
                pr.proxyPasswordEnc = sb != null ? sb.optString(
                        Sandbox.KEY_PROXY_PASSWORD_ENC, "") : "";
                pr.pinRecord = o.optString("pinRecord", "");
                pr.pinBiometric = o.optBoolean("pinBiometric", true);
                pr.pinFailures = o.optInt("pinFailures", 0);
                pr.pinLockedUntilMs = o.optLong("pinLockedUntilMs", 0);
                pr.wireguardEnc = o.optString("wireguardEnc", "");
                pr.wireguardName = o.optString("wireguardName", "");
                list.add(pr);
            }
        }
        return Profiles.normalize(list);
    }

    public static void saveProfiles(Context ctx,
                                    List<Profiles.Profile> profiles) {
        try {
            JSONArray arr = new JSONArray();
            for (Profiles.Profile pr : Profiles.normalize(profiles)) {
                JSONObject o = new JSONObject();
                o.put("id", pr.id);
                o.put("name", pr.name);
                JSONObject sb = sandboxToJson(pr.sandbox,
                        pr.proxyPasswordEnc);
                pr.proxyPasswordEnc = sb.optString(
                        Sandbox.KEY_PROXY_PASSWORD_ENC, "");
                o.put("sandbox", sb);
                o.put("pinRecord", pr.pinRecord == null ? ""
                        : pr.pinRecord);
                o.put("pinBiometric", pr.pinBiometric);
                o.put("pinFailures", pr.pinFailures);
                o.put("pinLockedUntilMs", pr.pinLockedUntilMs);
                o.put("wireguardEnc", pr.wireguardEnc == null ? ""
                        : pr.wireguardEnc);
                o.put("wireguardName", pr.wireguardName == null ? ""
                        : pr.wireguardName);
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("profiles", arr);
            writeJson(file(ctx, "profiles.json"), root);
        } catch (Exception ignored) {}
    }

    public static Profiles.Profile profileOf(Context ctx, Account a) {
        return Profiles.byId(loadProfiles(ctx),
                a == null ? Profiles.DEFAULT_ID : a.profileId);
    }

    /** Effective sandbox of one account. 1.9.16 phone has no
     *  profile grouping: after migrateFlatAccounts() every
     *  account carries its own config. The legacy profile
     *  fallback stays only so a not-yet-migrated (or restored
     *  old-backup) account resolves exactly as before. */
    public static Sandbox.Config effectiveSandbox(Context ctx,
                                                  Account a) {
        if (a == null) return new Sandbox.Config();
        return Profiles.effective(a.sandboxOverride,
                a.sandboxConfig(), profileOf(ctx, a));
    }

    /** App PIN lock + WireGuard record (1.9.16): the former
     *  default profile's record, kept in profiles.json so the
     *  PIN hash/biometric/lockout and the encrypted WireGuard
     *  config survive unchanged. Other legacy profiles' PIN/
     *  WireGuard records stay in the file untouched (inactive,
     *  never silently deleted). */
    public static Profiles.Profile appLockRecord(Context ctx) {
        return Profiles.byId(loadProfiles(ctx), Profiles.DEFAULT_ID);
    }

    /**
     * 1.9.16 phone migration, idempotent: pin each account's
     * effective sandbox (incl. inherited profile values and
     * the decrypted proxy password, re-encrypted on save) as
     * its own config, then flatten profile assignment. Login/
     * session data is never touched. Returns accounts changed.
     */
    public static int migrateFlatAccounts(Context ctx) {
        List<Account> accounts = loadAccounts(ctx);
        List<Profiles.Profile> profiles = loadProfiles(ctx);
        int changed = 0;
        for (Account a : accounts) {
            boolean flat = a.sandboxOverride
                    && Profiles.DEFAULT_ID.equals(a.profileId);
            if (flat) continue;
            Sandbox.Config eff = Profiles.effective(
                    a.sandboxOverride, a.sandboxConfig(),
                    Profiles.byId(profiles, a.profileId));
            a.sandboxUaPreset = eff.uaPreset;
            a.desktopSite = eff.desktopSite;
            a.proxyEnabled = eff.proxyEnabled;
            a.proxyType = eff.proxyType;
            a.proxyHost = eff.proxyHost;
            a.proxyPort = eff.proxyPort;
            a.proxyUser = eff.proxyUser;
            a.proxyPassword = eff.proxyPassword;
            a.proxyPasswordEnc = "";
            a.blockThirdPartyCookies = eff.blockThirdPartyCookies;
            a.doNotTrack = eff.doNotTrack;
            a.sandboxTimezone = eff.timezoneId;
            a.adBlock = eff.adBlock;
            a.adBlockAllowlist = eff.adBlockAllowlist;
            a.adBlockUpdateUrl = eff.adBlockUpdateUrl;
            a.darkPages = false;
            a.noImages = false;
            a.unlockCopy = false;
            a.profileId = Profiles.DEFAULT_ID;
            a.sandboxOverride = true;
            changed++;
        }
        if (changed > 0) saveAccounts(ctx, accounts);
        return changed;
    }

    // ---------- settings ----------

    /** Smooth mode (default ON): pause hidden pages, throttle scans. */
    /** Enter key: true = Enter sends (Shift+Enter newline), default on. */
    public static boolean enterToSend(Context ctx) {
        return settingBool(ctx, "enterToSend", true);
    }

    public static boolean smoothMode(Context ctx) {
        return settingBool(ctx, "smoothMode", true);
    }

    public static void setSmoothMode(Context ctx, boolean v) {
        putSetting(ctx, "smoothMode", v);
    }

    public static long accountsMtime(Context ctx) {
        File f = file(ctx, "accounts.json");
        return f.isFile() ? f.lastModified() : 0L;
    }

    public static int warmLimit(Context ctx) {
        JSONObject o = readJson(file(ctx, "settings.json"));
        int v = o != null ? o.optInt("warmLimit", 8) : 8;
        if (v != 1 && v != 2 && v != 3 && v != 5 && v != 15) v = 3;
        return v;
    }

    private static JSONObject settings(Context ctx) {
        // Cached by mtime+length: settingBool/String was a disk read +
        // JSON parse on every call (smoothMode, enterToSend, lock...).
        File f = file(ctx, "settings.json");
        long key = fileKey(f);
        if (settingsCache != null && key == settingsCacheKey) {
            try { return new JSONObject(settingsCache.toString()); }
            catch (Exception ignored) {}
        }
        JSONObject o = readJson(f);
        if (o == null) o = new JSONObject();
        settingsCache = o;
        settingsCacheKey = key;
        try { return new JSONObject(o.toString()); }
        catch (Exception e) { return o; }
    }

    public static void setWarmLimit(Context ctx, int v) {
        try {
            JSONObject o = settings(ctx);
            o.put("warmLimit", v);
            writeJsonFast(file(ctx, "settings.json"), o);
            settingsCache = o; settingsCacheKey = fileKey(file(ctx, "settings.json"));
        } catch (Exception ignored) {
        }
    }

    /** Last account the user was in; the launcher reopens it directly. */
    public static int lastSlot(Context ctx) {
        int v = settings(ctx).optInt("lastSlot", 0);
        return (v >= 1 && v <= SLOTS) ? v : 0;
    }

    public static void setLastSlot(Context ctx, int slot) {
        try {
            JSONObject o = settings(ctx);
            o.put("lastSlot", slot);
            writeJsonFast(file(ctx, "settings.json"), o);
            settingsCache = o; settingsCacheKey = fileKey(file(ctx, "settings.json"));
        } catch (Exception ignored) {
        }
    }

    public static String settingString(Context ctx, String key, String def) {
        return settings(ctx).optString(key, def);
    }

    public static boolean settingBool(Context ctx, String key, boolean def) {
        return settings(ctx).optBoolean(key, def);
    }

    public static long settingLong(Context ctx, String key, long def) {
        return settings(ctx).optLong(key, def);
    }

    public static int settingInt(Context ctx, String key, int def) {
        return settings(ctx).optInt(key, def);
    }

    public static void putSetting(Context ctx, String key, Object value) {
        try {
            JSONObject o = settings(ctx);
            if (value == null) o.remove(key); else o.put(key, value);
            writeJsonFast(file(ctx, "settings.json"), o);
            settingsCache = o; settingsCacheKey = fileKey(file(ctx, "settings.json"));
        } catch (Exception ignored) {
        }
    }

    /** Mark navigation inside the app so the app lock does not re-lock. */
    public static void touchInternalNav(Context ctx) {
        putSetting(ctx, "internalNavAt", System.currentTimeMillis());
    }

    public static boolean recentInternalNav(Context ctx, long withinMs) {
        long at = settingLong(ctx, "internalNavAt", 0);
        return at > 0 && System.currentTimeMillis() - at <= withinMs;
    }

    // ---------- per-slot state (written by the account process) ----------

    public static final class State {
        public String lastUrl = "";
        public String title = "";
        public long lastOpened;
        public int tokenPercent = -1; // weekly remaining %, -1 unknown
        // 1.9.7 second meter: additional tokens. -1 = absent/unknown
        // (badge hidden, never a fake 0%); unlimited confirmed by the
        // source with no percent shows infinity instead.
        public int tokenAdditionalPercent = -1;
        public boolean tokenAdditionalUnlimited = false;
        public String tokenAdditionalLeft = "";
        public long tokenAt = 0;
        // 1.9.12 ad/tracker blocker: cumulative blocked subresource
        // requests for this slot (flushed in batches, see
        // addBlocked). Persisted so settings can show the count.
        public long blockedCount = 0;
        // 1.9.16 unread conversations (distinct chats with new
        // messages); -1 unknown, 0 none. Red badge count.
        public int unreadChats = -1;
        public long unreadAt = 0;
        // 1.9.14 tabs within this account (persisted list +
        // active; restore lazy, only active loads immediately).
        public List<TabState.Tab> tabs = new ArrayList<>();
        public String activeTabId = "";
    }

    private static State copyState(State s) {
        State c = new State();
        c.lastUrl = s.lastUrl; c.title = s.title;
        c.lastOpened = s.lastOpened;
        c.tokenPercent = s.tokenPercent; c.tokenAt = s.tokenAt;
        c.tokenAdditionalPercent = s.tokenAdditionalPercent;
        c.tokenAdditionalUnlimited = s.tokenAdditionalUnlimited;
        c.tokenAdditionalLeft = s.tokenAdditionalLeft;
        c.blockedCount = s.blockedCount;
        c.unreadChats = s.unreadChats; c.unreadAt = s.unreadAt;
        for (TabState.Tab t : s.tabs) c.tabs.add(t.copy());
        c.activeTabId = s.activeTabId;
        return c;
    }

    /** Single writer for accNN-state.json: every field round-trips,
     *  so token/blocked/url updates can never erase each other. */
    private static void writeState(Context ctx, int slot, State s) {
        try {
            JSONObject o = new JSONObject();
            o.put("lastUrl", s.lastUrl == null ? "" : s.lastUrl);
            o.put("title", s.title == null ? "" : s.title);
            o.put("lastOpened", s.lastOpened);
            o.put("tokenPercent", s.tokenPercent);
            o.put("tokenAdditionalPercent", s.tokenAdditionalPercent);
            o.put("tokenAdditionalUnlimited", s.tokenAdditionalUnlimited);
            o.put("tokenAdditionalLeft",
                    s.tokenAdditionalLeft == null ? ""
                            : s.tokenAdditionalLeft);
            o.put("tokenAt", s.tokenAt);
            o.put("blockedCount", s.blockedCount);
            o.put("unreadChats", s.unreadChats);
            o.put("unreadAt", s.unreadAt);
            JSONArray tabArr = new JSONArray();
            for (TabState.Tab t : s.tabs) {
                if (t.incognito) continue; // never persisted
                JSONObject to = new JSONObject();
                to.put("id", t.id);
                to.put("url", t.url);
                to.put("title", t.title == null ? "" : t.title);
                to.put("pinned", t.pinned);
                to.put("group", t.group == null ? "" : t.group);
                tabArr.put(to);
            }
            o.put("tabs", tabArr);
            o.put("activeTabId",
                    s.activeTabId == null ? "" : s.activeTabId);
            writeJsonFast(file(ctx, suffix(slot) + "-state.json"), o);
            stateCache.put(slot, copyState(s));
            stateCacheKey.put(slot,
                    fileKey(file(ctx, suffix(slot) + "-state.json")));
        } catch (Exception ignored) {
        }
    }

    public static State loadState(Context ctx, int slot) {
        long key = fileKey(file(ctx, suffix(slot) + "-state.json"));
        State cached = stateCache.get(slot);
        if (cached != null && stateCacheKey.getOrDefault(slot, -2L) == key) {
            return copyState(cached);
        }
        State s = new State();
        JSONObject o = readJson(file(ctx, suffix(slot) + "-state.json"));
        if (o != null) {
            s.lastUrl = o.optString("lastUrl", "");
            s.title = o.optString("title", "");
            s.lastOpened = o.optLong("lastOpened", 0);
            s.tokenPercent = o.optInt("tokenPercent", -1);
            s.tokenAdditionalPercent = o.optInt("tokenAdditionalPercent", -1);
            s.tokenAdditionalUnlimited =
                    o.optBoolean("tokenAdditionalUnlimited", false);
            s.tokenAdditionalLeft = o.optString("tokenAdditionalLeft", "");
            s.tokenAt = o.optLong("tokenAt", 0);
            s.blockedCount = Math.max(0, o.optLong("blockedCount", 0));
            s.unreadChats = o.optInt("unreadChats", -1);
            s.unreadAt = o.optLong("unreadAt", 0);
            JSONArray tabArr = o.optJSONArray("tabs");
            if (tabArr != null) {
                for (int i = 0; i < tabArr.length(); i++) {
                    JSONObject to = tabArr.optJSONObject(i);
                    if (to != null) {
                        TabState.Tab tab = new TabState.Tab(
                                to.optString("id", ""),
                                to.optString("url", HOME_URL),
                                to.optString("title", ""));
                        tab.pinned = to.optBoolean("pinned", false);
                        tab.group = to.optString("group", "");
                        s.tabs.add(tab);
                    }
                }
            }
            s.activeTabId = o.optString("activeTabId", "");
            // Legacy state (no tabs): seed one tab from lastUrl.
            if (s.tabs.isEmpty() && s.lastUrl != null
                    && s.lastUrl.startsWith("http")
                    && !isRemovedAppUrl(s.lastUrl)) {
                s.tabs.add(new TabState.Tab("t-legacy", s.lastUrl,
                        s.title));
                s.activeTabId = "t-legacy";
            }
        }
        stateCache.put(slot, copyState(s));
        stateCacheKey.put(slot, key);
        return s;
    }

    public static void saveState(Context ctx, int slot, String url, String title, long opened) {
        try {
            State old = loadState(ctx, slot);
            String newUrl = url != null && !url.isEmpty() ? url : old.lastUrl;
            String newTitle = title != null && !title.isEmpty() ? title : old.title;
            long newOpened = opened > 0 ? opened : old.lastOpened;
            // SPA history fires constantly with the same url/title:
            // skip the disk write entirely when nothing changed.
            if (newUrl.equals(old.lastUrl) && newTitle.equals(old.title)
                    && newOpened == old.lastOpened) return;
            State next = copyState(old);
            next.lastUrl = newUrl;
            next.title = newTitle;
            next.lastOpened = newOpened;
            writeState(ctx, slot, next);
        } catch (Exception ignored) {
        }
    }

    /** Persist tab list + active tab for a slot (cap 8). */
    public static void saveTabs(Context ctx, int slot,
                                TabState.State tabs) {
        try {
            State next = copyState(loadState(ctx, slot));
            TabState.State clean = TabState.sanitize(
                    tabs == null ? null : tabs.tabs,
                    tabs == null ? "" : tabs.activeId, HOME_URL);
            next.tabs = clean.tabs;
            next.activeTabId = clean.activeId;
            TabState.Tab active = clean.active();
            if (active != null) {
                next.lastUrl = active.url;
                if (active.title != null && !active.title.isEmpty()) {
                    next.title = active.title;
                }
            }
            writeState(ctx, slot, next);
        } catch (Exception ignored) {}
    }

    public static TabState.State loadTabs(Context ctx, int slot) {
        State s = loadState(ctx, slot);
        return TabState.sanitize(s.tabs, s.activeTabId,
                homeUrlForSlot(ctx, slot));
    }

    public static void saveToken(Context ctx, int slot, int pct) {
        if (pct < 0 || pct > 100) return;
        State old = loadState(ctx, slot);
        saveTokenMeters(ctx, slot, pct, old.tokenAdditionalPercent,
                old.tokenAdditionalUnlimited, old.tokenAdditionalLeft);
    }

    /** Save both token meters. A meter reported unknown (-1) never
     *  erases a known stored value: badges must not disappear or
     *  fall back to -- on account switch / a failed light read.
     *  Only a source-confirmed value (incl. real 0%) replaces it. */
    public static void saveTokenMeters(Context ctx, int slot, int weekly,
            int additional, boolean additionalUnlimited,
            String additionalLeft) {
        try {
            State old = loadState(ctx, slot);
            int w = weekly >= 0 && weekly <= 100 ? weekly : old.tokenPercent;
            int a = additional >= 0 && additional <= 100
                    ? additional : old.tokenAdditionalPercent;
            boolean unlim = additionalUnlimited
                    || (additional < 0 && old.tokenAdditionalUnlimited);
            String left = additionalLeft != null
                    && !additionalLeft.isEmpty() ? additionalLeft
                    : old.tokenAdditionalLeft;
            State next = copyState(old);
            next.tokenPercent = w;
            next.tokenAdditionalPercent = a;
            next.tokenAdditionalUnlimited = unlim;
            next.tokenAdditionalLeft = left == null ? "" : left;
            next.tokenAt = System.currentTimeMillis();
            writeState(ctx, slot, next);
        } catch (Exception ignored) {}
    }

    /** Save unread-conversation count. Unknown (-1) never
     *  erases the last known count; a real 0 clears the badge. */
    public static void saveUnreadChats(Context ctx, int slot, int count) {
        if (count < 0) return;
        State next = copyState(loadState(ctx, slot));
        next.unreadChats = count;
        next.unreadAt = System.currentTimeMillis();
        writeState(ctx, slot, next);
    }

    /** Add to the cumulative blocked-request count. Callers batch
     *  (shouldInterceptRequest runs on a background thread and must
     *  not hit disk per request). Synchronized: the account process
     *  is the only writer, but its threads must not race. */
    public static synchronized void addBlocked(Context ctx, int slot,
                                               long delta) {
        if (delta <= 0) return;
        State next = copyState(loadState(ctx, slot));
        next.blockedCount += delta;
        writeState(ctx, slot, next);
    }

    public static synchronized void resetBlocked(Context ctx, int slot) {
        State next = copyState(loadState(ctx, slot));
        if (next.blockedCount == 0) return;
        next.blockedCount = 0;
        writeState(ctx, slot, next);
    }

    /** Change key over every account's token state + off flag, so a
     *  strip in another process rebuilds when any badge changes
     *  (accounts.json mtime alone missed token-only updates). */
    public static long tokenStateKey(Context ctx) {
        long h = 1469598103934665603L;
        for (Account a : loadAccounts(ctx)) {
            State st = loadState(ctx, a.slot);
            long v = a.slot * 1000003L + (a.off ? 7 : 0) + a.sleepMode * 17L
                    + (st.tokenPercent + 2) * 131L
                    + (st.tokenAdditionalPercent + 2) * 137L
                    + (st.tokenAdditionalUnlimited ? 139 : 0)
                    + (st.unreadChats + 2) * 149L
                    + st.tokenAt / 1000L;
            h = (h ^ v) * 1099511628211L;
        }
        return h;
    }

    public static int sleepMode(Context ctx, int slot) {
        try { return loadAccount(ctx, slot).sleepMode; }
        catch (Exception e) { return 0; }
    }

    public static boolean isOff(Context ctx, int slot) {
        try { return loadAccount(ctx, slot).off; }
        catch (Exception e) { return false; }
    }

    public static void deleteState(Context ctx, int slot) {
        file(ctx, suffix(slot) + "-state.json").delete();
        file(ctx, suffix(slot) + "-draft.txt").delete();
    }

    /** Composer draft for a slot, kept across leave/return/process death. */
    public static void saveDraft(Context ctx, int slot, String draft) {
        try {
            java.io.File f = file(ctx, suffix(slot) + "-draft.txt");
            if (draft == null || draft.trim().isEmpty()) {
                f.delete();
                return;
            }
            java.nio.file.Files.write(f.toPath(),
                    draft.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    public static String loadDraft(Context ctx, int slot) {
        try {
            java.io.File f = file(ctx, suffix(slot) + "-draft.txt");
            if (!f.isFile()) return "";
            return new String(java.nio.file.Files.readAllBytes(f.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    /** True if the slot profile holds a Cookies store (i.e. login data). */
    public static boolean hasLoginData(Context ctx, int slot) {
        File dir = profileDir(ctx, slot);
        String[] candidates = {
                "Default/Cookies", "Cookies", "Default/Network/Cookies", "Network/Cookies"
        };
        for (String c : candidates) {
            File f = new File(dir, c);
            if (f.isFile() && f.length() > 0) return true;
        }
        return false;
    }

    // ---------- open order / warm limit ----------

    public static List<Integer> openOrder(Context ctx) {
        List<Integer> out = new ArrayList<>();
        JSONObject o = readJson(file(ctx, "open-order.json"));
        JSONArray arr = o != null ? o.optJSONArray("order") : null;
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                int v = arr.optInt(i, 0);
                if (v >= 1 && v <= SLOTS && !out.contains(v)) out.add(v);
            }
        }
        return out;
    }

    private static void saveOpenOrder(Context ctx, List<Integer> order) {
        try {
            JSONArray arr = new JSONArray();
            for (int v : order) arr.put(v);
            JSONObject o = new JSONObject();
            o.put("order", arr);
            writeJsonFast(file(ctx, "open-order.json"), o);
        } catch (Exception ignored) {
        }
    }

    public static void removeFromOpenOrder(Context ctx, int slot) {
        List<Integer> order = openOrder(ctx);
        if (order.remove(Integer.valueOf(slot))) saveOpenOrder(ctx, order);
    }

    public static void clearOpenOrder(Context ctx) {
        saveOpenOrder(ctx, new ArrayList<>());
    }

    /**
     * Record that {@code slot} is being opened and close the oldest warm
     * accounts beyond the configured limit (never the one being opened).
     * Closing an already-dead slot is harmless: the broadcast just goes nowhere.
     */
    public static void recordOpenedAndEnforceWarm(Context ctx, int slot) {
        List<Integer> order = openOrder(ctx);
        order.remove(Integer.valueOf(slot));
        order.add(slot);
        int limit = Perf.effectiveWarmLimit(warmLimit(ctx), smoothMode(ctx));
        while (order.size() > limit) {
            int oldest = order.get(0);
            if (oldest == slot) break;
            order.remove(0);
            sendCloseSlot(ctx, oldest);
        }
        saveOpenOrder(ctx, order);
    }

    public static void sendCloseSlot(Context ctx, int slot) {
        Intent i = new Intent(ACTION_CLOSE_SLOT);
        i.setPackage(ctx.getPackageName());
        i.putExtra(EXTRA_SLOT, slot);
        ctx.sendBroadcast(i);
    }

    public static void sendCloseAll(Context ctx) {
        sendCloseAll(ctx, false);
    }

    /** force=true also stops keep-alive services (backup/restore/delete). */
    public static void sendCloseAll(Context ctx, boolean force) {
        Intent i = new Intent(ACTION_CLOSE_ALL);
        i.setPackage(ctx.getPackageName());
        i.putExtra(EXTRA_FORCE, force);
        ctx.sendBroadcast(i);
        clearOpenOrder(ctx);
    }

    public static int keepAliveCount(Context ctx) {
        int n = 0;
        for (Account a : loadAccounts(ctx)) if (a.keepAlive) n++;
        return n;
    }

    /** Launch (or bring to front) the warm task of a slot. */
    public static void openSlot(Context ctx, int slot) {
        touchInternalNav(ctx);
        setLastSlot(ctx, slot);
        recordOpenedAndEnforceWarm(ctx, slot);
        Intent i = new Intent(ctx, activityClass(slot));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }

    public static final String EXTRA_SEPARATE_WINDOW = "separateWindow";

    /**
     * Open a slot in its OWN window/task, laptop-style. Each slot already
     * has its own taskAffinity+process; NEW_TASK|MULTIPLE_TASK gives it a
     * separate task, LAUNCH_ADJACENT asks Android to place it beside the
     * current window in split-screen (honoured when the caller is already
     * in multi-window mode; otherwise the task opens full-screen and the
     * user can split it from Recents). Launch bounds (right half) are a
     * hint for freeform/pop-up modes on ROMs that support them.
     */
    public static void openSlotSeparate(Context ctx, int slot) {
        touchInternalNav(ctx);
        setLastSlot(ctx, slot);
        recordOpenedAndEnforceWarm(ctx, slot);
        Intent i = new Intent(ctx, activityClass(slot));
        i.putExtra(EXTRA_SEPARATE_WINDOW, true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
        try {
            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            ActivityOptions opts = ActivityOptions.makeBasic();
            opts.setLaunchBounds(new Rect(dm.widthPixels / 2, 0,
                    dm.widthPixels, dm.heightPixels));
            ctx.startActivity(i, opts.toBundle());
        } catch (Exception e) {
            ctx.startActivity(i);
        }
    }

    // ---------- 1.9.15: adblock rules / media registry ----------

    /** Downloaded EasyList-style rules (user-chosen URL only). */
    public static File adBlockRulesFile(Context ctx) {
        return file(ctx, "adblock-rules.txt");
    }

    public static String loadAdBlockRules(Context ctx) {
        try {
            File f = adBlockRulesFile(ctx);
            if (!f.isFile() || f.length() > 8L * 1024 * 1024) return "";
            return new String(java.nio.file.Files.readAllBytes(
                    f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    public static boolean saveAdBlockRules(Context ctx, String text) {
        try {
            if (text == null || text.length() > 8 * 1024 * 1024) {
                return false;
            }
            java.nio.file.Files.write(adBlockRulesFile(ctx).toPath(),
                    text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
