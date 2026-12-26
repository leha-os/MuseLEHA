package com.leha.museleha;

import androidx.webkit.ProxyConfig;
import androidx.webkit.ProxyController;
import androidx.webkit.WebViewFeature;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Real per-account proxy on Android via AndroidX WebKit
 * ProxyController (PROXY_OVERRIDE), vendored from 1.9.13
 * (android/vendor/androidx-webkit-1.12.1, Apache-2.0).
 *
 * ProxyController's override is process-wide, not per-WebView.
 * MuseLEHA runs every account slot in its own process (:accNN),
 * so applying the override inside the account process is
 * effectively per-account: other accounts' processes keep their
 * own override (or none). Therefore apply() must only be called
 * from an account process, never from the main/settings process.
 *
 * Apply is asynchronous: setProxyOverride/clearProxyOverride
 * report completion through a callback. State is tracked here so
 * the UI can say Đang áp dụng / Đã áp dụng / Không hỗ trợ trên
 * máy này honestly, and so the first page load can wait for the
 * override instead of racing it (needsWait + apply listener).
 * Re-applying the same config is a no-op (popup WebViews and
 * onResume refreshes call apply repeatedly).
 *
 * ProxyConfig has no username/password API. HTTP proxy auth is
 * answered in AccountActivity.onReceivedHttpAuthRequest, only
 * for a challenge whose host exactly matches the configured
 * proxy host, using the KeyStore-encrypted stored credentials.
 * SOCKS5 with username/password auth is a known WebView limit:
 * the rule is applied but Chromium may not answer SOCKS auth,
 * so authenticated SOCKS5 may fail to connect; unauthenticated
 * SOCKS5 and HTTP/HTTPS proxies work. This is stated in the
 * settings note, not hidden.
 */
public final class SandboxProxy {
    private SandboxProxy() {}

    public static final int RESULT_APPLIED = 0;
    public static final int RESULT_CLEARED = 1;
    public static final int RESULT_UNAVAILABLE = 2;
    public static final int RESULT_FAILED = 3;
    public static final int RESULT_APPLYING = 4;

    public static final int STATE_IDLE = 0;
    public static final int STATE_APPLYING = 1;
    public static final int STATE_APPLIED = 2;
    public static final int STATE_CLEARED = 3;
    public static final int STATE_UNSUPPORTED = 4;
    public static final int STATE_FAILED = 5;

    private static Boolean availableCache;
    private static int state = STATE_IDLE;
    private static String appliedKey;
    private static String applyingKey;
    private static final List<Runnable> settleListeners =
            new ArrayList<>();

    /** True when this device's WebView provider supports
     *  PROXY_OVERRIDE. The library itself is always bundled
     *  from 1.9.13; support depends on the WebView provider. */
    public static boolean isAvailable() {
        if (availableCache == null) {
            boolean ok;
            try {
                ok = WebViewFeature.isFeatureSupported(
                        WebViewFeature.PROXY_OVERRIDE);
            } catch (Throwable t) {
                ok = false;
            }
            availableCache = ok;
        }
        return availableCache;
    }

    public static synchronized int state() {
        return state;
    }

    /** Human status for the current process, for chips/logs. */
    public static synchronized String statusLabel() {
        switch (state) {
            case STATE_APPLYING: return "Đang áp dụng proxy…";
            case STATE_APPLIED: return "Đã áp dụng proxy";
            case STATE_CLEARED: return "Đã tắt proxy";
            case STATE_UNSUPPORTED:
                return "Proxy không hỗ trợ trên máy này";
            case STATE_FAILED: return "Áp dụng proxy thất bại";
            default: return "Proxy chưa áp dụng";
        }
    }

    /** Settings note, computed live so it never overclaims.
     *  Settings runs in the main process, so this describes
     *  capability; the applied state itself lives in (and is
     *  reported from) the account process. */
    public static String statusNote() {
        if (isAvailable()) {
            return "Proxy áp dụng thật riêng cho tiến trình của"
                    + " tài khoản này khi mở tài khoản"
                    + " (ProxyController), localhost luôn đi thẳng."
                    + " SOCKS5 có mật khẩu có thể không kết nối"
                    + " được do giới hạn WebView; HTTP/HTTPS và"
                    + " SOCKS5 không mật khẩu chạy bình thường.";
        }
        return "Không hỗ trợ trên máy này: WebView của máy không"
                + " có PROXY_OVERRIDE nên proxy Android chưa chạy"
                + " thật (cấu hình vẫn lưu mã hoá; Desktop áp dụng"
                + " bình thường).";
    }

    /** True when a first page load should wait for the override
     *  callback so the first request already goes via proxy. */
    public static synchronized boolean needsWait(Sandbox.Config cfg) {
        if (cfg == null || !cfg.proxyEnabled || !isAvailable()) {
            return false;
        }
        return !(state == STATE_APPLIED
                && cfg.key().equals(appliedKey));
    }

    public static int apply(Sandbox.Config cfg) {
        return apply(cfg, null);
    }

    /**
     * Apply (or clear) this account's proxy in the current
     * process. Call only from the account's own process.
     * {@code onSettled} runs once the override callback fires
     * (or immediately when already applied/unsupported/failed);
     * it may run on an arbitrary thread — post to the UI thread
     * before touching views. Returns a RESULT_* code.
     */
    public static int apply(Sandbox.Config cfg, Runnable onSettled) {
        boolean enabled = cfg != null && cfg.proxyEnabled;
        if (enabled && !isAvailable()) {
            synchronized (SandboxProxy.class) {
                state = STATE_UNSUPPORTED;
                appliedKey = null;
                applyingKey = null;
            }
            runQuietly(onSettled);
            return RESULT_UNAVAILABLE;
        }
        String key = enabled ? cfg.key() : "";
        synchronized (SandboxProxy.class) {
            if (enabled && state == STATE_APPLIED
                    && key.equals(appliedKey)) {
                runQuietly(onSettled);
                return RESULT_APPLIED;
            }
            if (!enabled && state == STATE_CLEARED) {
                runQuietly(onSettled);
                return RESULT_CLEARED;
            }
            if (state == STATE_APPLYING && key.equals(applyingKey)) {
                if (onSettled != null) settleListeners.add(onSettled);
                return RESULT_APPLYING;
            }
            state = STATE_APPLYING;
            applyingKey = key;
            if (onSettled != null) settleListeners.add(onSettled);
        }
        Executor direct = Runnable::run;
        try {
            ProxyController controller = ProxyController.getInstance();
            if (!enabled) {
                controller.clearProxyOverride(direct,
                        () -> settle(STATE_CLEARED, null));
                return RESULT_APPLYING;
            }
            String rule = Sandbox.proxyRule(cfg);
            if (rule == null) {
                settle(STATE_FAILED, null);
                return RESULT_FAILED;
            }
            ProxyConfig.Builder builder = new ProxyConfig.Builder()
                    .addProxyRule(rule);
            for (String bypass : Sandbox.proxyBypassRules()) {
                builder.addBypassRule(bypass);
            }
            controller.setProxyOverride(builder.build(), direct,
                    () -> settle(STATE_APPLIED, key));
            return RESULT_APPLYING;
        } catch (Throwable t) {
            settle(STATE_FAILED, null);
            return RESULT_FAILED;
        }
    }

    private static void settle(int newState, String key) {
        List<Runnable> listeners;
        synchronized (SandboxProxy.class) {
            state = newState;
            appliedKey = newState == STATE_APPLIED ? key : null;
            applyingKey = null;
            listeners = new ArrayList<>(settleListeners);
            settleListeners.clear();
        }
        for (Runnable r : listeners) runQuietly(r);
    }

    private static void runQuietly(Runnable r) {
        if (r == null) return;
        try {
            r.run();
        } catch (Throwable ignored) {
        }
    }
}
