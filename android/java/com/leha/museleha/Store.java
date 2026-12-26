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
        c.app=a.app;c.note=a.note;c.pinned=a.pinned;c.sortOrder=a.sortOrder;c.off=a.off;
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
        public int sortOrder = 0; // user drag order in the strip (0 = slot)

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
                        a.sortOrder = o.optInt("sortOrder", i);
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
                o.put("sortOrder", a.sortOrder == 0 ? a.slot : a.sortOrder);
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
        a.sortOrder = a.slot;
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
    }

    public static State loadState(Context ctx, int slot) {
        long key = fileKey(file(ctx, suffix(slot) + "-state.json"));
        State cached = stateCache.get(slot);
        if (cached != null && stateCacheKey.getOrDefault(slot, -2L) == key) {
            State c = new State();
            c.lastUrl=cached.lastUrl;c.title=cached.title;
            c.lastOpened=cached.lastOpened;
            c.tokenPercent=cached.tokenPercent;c.tokenAt=cached.tokenAt;
            c.tokenAdditionalPercent=cached.tokenAdditionalPercent;
            c.tokenAdditionalUnlimited=cached.tokenAdditionalUnlimited;
            c.tokenAdditionalLeft=cached.tokenAdditionalLeft;
            return c;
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
        }
        State snap = new State();
        snap.lastUrl=s.lastUrl;snap.title=s.title;snap.lastOpened=s.lastOpened;
        snap.tokenPercent=s.tokenPercent;snap.tokenAt=s.tokenAt;
        snap.tokenAdditionalPercent=s.tokenAdditionalPercent;
        snap.tokenAdditionalUnlimited=s.tokenAdditionalUnlimited;
        snap.tokenAdditionalLeft=s.tokenAdditionalLeft;
        stateCache.put(slot, snap);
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
            JSONObject o = new JSONObject();
            o.put("lastUrl", newUrl);
            o.put("title", newTitle);
            o.put("lastOpened", newOpened);
            o.put("tokenPercent", old.tokenPercent);
            o.put("tokenAdditionalPercent", old.tokenAdditionalPercent);
            o.put("tokenAdditionalUnlimited", old.tokenAdditionalUnlimited);
            o.put("tokenAdditionalLeft", old.tokenAdditionalLeft);
            o.put("tokenAt", old.tokenAt);
            writeJsonFast(file(ctx, suffix(slot) + "-state.json"), o);
            State snap = new State();
            snap.lastUrl = newUrl; snap.title = newTitle;
            snap.lastOpened = newOpened;
            snap.tokenPercent = old.tokenPercent; snap.tokenAt = old.tokenAt;
            snap.tokenAdditionalPercent = old.tokenAdditionalPercent;
            snap.tokenAdditionalUnlimited = old.tokenAdditionalUnlimited;
            snap.tokenAdditionalLeft = old.tokenAdditionalLeft;
            stateCache.put(slot, snap);
            stateCacheKey.put(slot, fileKey(file(ctx, suffix(slot) + "-state.json")));
        } catch (Exception ignored) {
        }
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
            JSONObject o = new JSONObject();
            o.put("lastUrl", old.lastUrl);
            o.put("title", old.title);
            o.put("lastOpened", old.lastOpened);
            o.put("tokenPercent", w);
            o.put("tokenAdditionalPercent", a);
            o.put("tokenAdditionalUnlimited", unlim);
            o.put("tokenAdditionalLeft", left == null ? "" : left);
            long now = System.currentTimeMillis();
            o.put("tokenAt", now);
            writeJsonFast(file(ctx, suffix(slot) + "-state.json"), o);
            State snap = new State();
            snap.lastUrl = old.lastUrl; snap.title = old.title;
            snap.lastOpened = old.lastOpened;
            snap.tokenPercent = w; snap.tokenAt = now;
            snap.tokenAdditionalPercent = a;
            snap.tokenAdditionalUnlimited = unlim;
            snap.tokenAdditionalLeft = left == null ? "" : left;
            stateCache.put(slot, snap);
            stateCacheKey.put(slot,
                    fileKey(file(ctx, suffix(slot) + "-state.json")));
        } catch (Exception ignored) {}
    }

    /** Change key over every account's token state + off flag, so a
     *  strip in another process rebuilds when any badge changes
     *  (accounts.json mtime alone missed token-only updates). */
    public static long tokenStateKey(Context ctx) {
        long h = 1469598103934665603L;
        for (Account a : loadAccounts(ctx)) {
            State st = loadState(ctx, a.slot);
            long v = a.slot * 1000003L + (a.off ? 7 : 0)
                    + (st.tokenPercent + 2) * 131L
                    + (st.tokenAdditionalPercent + 2) * 137L
                    + (st.tokenAdditionalUnlimited ? 139 : 0)
                    + st.tokenAt / 1000L;
            h = (h ^ v) * 1099511628211L;
        }
        return h;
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
}
