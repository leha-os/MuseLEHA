package com.leha.museleha;

import android.content.Context;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;

import java.io.File;

/**
 * Burn / selective wipe (1.9.15, Pawxy Vanish lesson): actually
 * deletes the chosen data for ONE account (its process + WebView
 * data directory), never other accounts. Scopes are independent:
 * cookies+site storage (logs the account out — warned in UI),
 * cache only (login kept), history/tabs (login kept). Incognito
 * burn deletes the incognito Chromium profile outright.
 */
public final class Burn {
    private Burn() {}

    public static final int COOKIES = 1;
    public static final int CACHE = 2;
    public static final int HISTORY = 4;

    public interface Done { void run(String summary); }

    /**
     * Wipe selected scopes for this slot. {@code views} are the
     * account's live WebViews (cache/history clearing is per-view
     * plus on-disk cache dirs). Callback on the calling thread
     * after async cookie flush completes (or immediately).
     */
    public static void burn(Context ctx, int slot, int scopes,
                            Iterable<WebView> views, Done done) {
        StringBuilder summary = new StringBuilder();
        if ((scopes & CACHE) != 0) {
            if (views != null) {
                for (WebView v : views) {
                    try { v.clearCache(true); } catch (Exception ignored) {}
                }
            }
            clearCacheDirs(Store.profileDir(ctx, slot));
            summary.append("đã xoá bộ nhớ đệm");
        }
        if ((scopes & HISTORY) != 0) {
            if (views != null) {
                for (WebView v : views) {
                    try { v.clearHistory(); } catch (Exception ignored) {}
                    try { v.clearFormData(); } catch (Exception ignored) {}
                }
            }
            // Reset persisted tabs/lastUrl to home; login untouched.
            Store.State s = Store.loadState(ctx, slot);
            s.lastUrl = Store.HOME_URL;
            s.title = "";
            TabState.State fresh = TabState.sanitize(null, "",
                    Store.HOME_URL);
            Store.saveTabs(ctx, slot, fresh);
            Store.saveState(ctx, slot, Store.HOME_URL, "",
                    System.currentTimeMillis());
            Store.saveDraft(ctx, slot, "");
            if (summary.length() > 0) summary.append(" · ");
            summary.append("đã xoá lịch sử/thẻ");
        }
        if ((scopes & COOKIES) != 0) {
            try {
                WebStorage.getInstance().deleteAllData();
            } catch (Exception ignored) {}
            // On-disk site storage inside this slot's profile only.
            File profile = Store.profileDir(ctx, slot);
            deleteNamed(profile, "Local Storage");
            deleteNamed(profile, "Session Storage");
            deleteNamed(profile, "IndexedDB");
            deleteNamed(profile, "databases");
            deleteNamed(profile, "Service Worker");
            if (summary.length() > 0) summary.append(" · ");
            summary.append("đã xoá cookie/dữ liệu trang (cần đăng nhập lại)");
            try {
                CookieManager cm = CookieManager.getInstance();
                cm.removeAllCookies(ok -> {
                    try { cm.flush(); } catch (Exception ignored) {}
                    if (done != null) done.run(summary.toString());
                });
                return;
            } catch (Exception ignored) {}
        }
        if (done != null) done.run(summary.toString());
    }

    /** Delete the incognito Chromium profile (all its cookies/
     *  storage/cache) via AndroidX multi-profile when supported.
     *  Returns false when the WebView provider lacks it — caller
     *  must say so honestly instead of claiming a wipe. */
    public static boolean burnIncognitoProfile(String profileName) {
        try {
            if (!androidx.webkit.WebViewFeature.isFeatureSupported(
                    androidx.webkit.WebViewFeature.MULTI_PROFILE)) {
                return false;
            }
            return androidx.webkit.ProfileStore.getInstance()
                    .deleteProfile(profileName);
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean multiProfileSupported() {
        try {
            return androidx.webkit.WebViewFeature.isFeatureSupported(
                    androidx.webkit.WebViewFeature.MULTI_PROFILE);
        } catch (Exception e) {
            return false;
        }
    }

    private static void deleteNamed(File dir, String name) {
        if (dir == null) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.getName().equals(name)) {
                Backup.deleteRecursively(child);
            } else if (child.isDirectory()) {
                deleteNamed(child, name);
            }
        }
    }

    private static void clearCacheDirs(File dir) {
        if (dir == null) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                if (Backup.isCacheDir(child.getName())) {
                    Backup.deleteRecursively(child);
                } else {
                    clearCacheDirs(child);
                }
            }
        }
    }
}
