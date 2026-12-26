package com.leha.museleha;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.DownloadManager;
import android.app.PictureInPictureParams;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.util.Rational;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Process;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.HttpAuthHandler;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.ScriptHandler;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.text.SimpleDateFormat;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * One Muse account. Each slot runs in its own process (:accNN) with its own
 * WebView data directory suffix, so cookies/localStorage/IndexedDB are fully
 * isolated between accounts. The warm task is reused on switch (instant).
 */
public abstract class AccountActivity extends Activity {
    protected abstract int slot();

    private static final int REQ_FILE_CHOOSER = 41;
    private static final int REQ_WEB_PERMISSIONS = 42;

    private WebView webView;
    // 1.9.14 tabs within this account: webView is always the
    // ACTIVE tab's view; background tabs keep their own WebView
    // (own URL/history) hidden in contentBox, same process/login/
    // sandbox/proxy. Lazy: a tab's WebView is created on first
    // switch, so restore loads only the active tab.
    private TabState.State tabState;
    private final java.util.Map<String, WebView> tabViews =
            new java.util.LinkedHashMap<>();
    private LinearLayout tabStripBox;
    private HorizontalScrollView tabStripScroll;
    private ProgressBar progress;
    private LinearLayout stripBox;
    private HorizontalScrollView stripScroll;
    private View activeItem;
    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest pendingPermission;
    private String[] pendingAndroidPermissions;
    private BroadcastReceiver closeReceiver;
    private boolean closing;
    private AutoEngine.Bridge bridge;
    private String pendingDraft = "";
    private LinearLayout statusChip;
    private TextView statusText;
    private final Runnable hideStatusChip = () -> {
        if (statusChip != null) statusChip.setVisibility(View.GONE);
    };
    private long lastInjectAt;
    private String lastInjectUrl;
    private String lastInjectConfig;
    private FrameLayout contentBox;
    private FrameLayout popupBox;
    private WebView popupView;
    private boolean loadErrorShown;
    private LinearLayout panelBox;
    // 0 none, 1 jobs, 2 downloads, 3 log, 4 settings
    private int panelIndex = 0;
    private LinearLayout rootLayout;
    private LinearLayout barLayout;
    private View reloadButton;
    private View reloadIcon;
    private boolean reloading;
    private boolean reloadPending;
    private android.animation.ObjectAnimator reloadSpin;
    private boolean compactWindow;
    private boolean tokenResumed;
    private boolean tokenInFlight;
    private long tokenArmedUntil;
    private int tokenFailures;
    private String tokenDiag = "";
    private final Runnable tokenRunnable = () -> scanTokenUsage(false, null);
    private View dragItem;
    private float dragStartX;
    private float dragLastX;
    private boolean dragMoved;
    private boolean suppressStripClick;
    private long stripKey = -1;
    private final Runnable stripRebuild = () -> {
        updateTaskDescription();
        rebuildStrip();
    };
    private long lastResumeWriteAt;
    private long lastCookieFlushAt;
    private long createdAtMs;
    private boolean inPip;
    // 1.9.12 per-profile sandbox state for THIS slot/process only.
    private String originalUa; // stripped WebView UA, for Mặc định
    private volatile Sandbox.Config sandboxCfg;
    private String sandboxKeyApplied;
    private String proxyLoggedKey;
    // 1.9.13 document-start identity script handlers, per view.
    private final java.util.Map<WebView, ScriptHandler> docStartHandlers =
            new java.util.WeakHashMap<>();
    private final java.util.Map<WebView, String> docStartKeys =
            new java.util.WeakHashMap<>();
    // Dedupe the "Đã tự duyệt" chip: at most once per 8s window,
    // however many approve callbacks arrive (1.9.13 bug fix).
    private long lastApproveChipAt;
    private final AtomicInteger blockedPending = new AtomicInteger();
    // 1.9.15: adblock matcher (built lazily, only when on),
    // passive media sniff list (no polling), page editor state.
    private volatile AdBlock.Matcher adBlockMatcher;
    private volatile String adBlockMatcherKey = "";
    private volatile String lastPageUrl = "";
    private final java.util.List<MediaSniff.Item> sniffedMedia =
            java.util.Collections.synchronizedList(new ArrayList<>());
    private boolean editorOpen = false;
    private boolean profileGatePending = false;
    private volatile long lastBlockedFlushAt;
    private static final String[] PANEL_LABELS = {"", "Lịch gửi việc", "Tải về",
            "Nhật ký", "Cài đặt tài khoản"};
    private static final int[] PANEL_ICONS = {0, R.drawable.ic_calendar,
            R.drawable.ic_download, R.drawable.ic_list,
            R.drawable.ic_settings};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Must run before any WebView/CookieManager use in this process.
        // If the keep-alive service already created a WebView in this
        // process, the same suffix is already set and sharing is intended.
        try {
            WebView.setDataDirectorySuffix(Store.suffix(slot()));
        } catch (IllegalStateException ignored) {
        }
        super.onCreate(savedInstanceState);
        createdAtMs = System.currentTimeMillis();
        // Warm DNS/TLS host resolution off the main thread so the cold
        // page load does not pay it serially.
        new Thread(() -> {
            try { java.net.InetAddress.getAllByName("muse.ai"); }
            catch (Exception ignored) {}
        }, "museleha-preconnect").start();
        Store.Account account = Store.loadAccount(this, slot());
        tabState = Store.loadTabs(this, slot());
        // 1.9.15 profile lock: locked profile asks PIN/biometric
        // before the first page load in this process.
        final Profiles.Profile gateProfile =
                Store.profileOf(this, account);
        profileGatePending = !ProfileLockUi.isUnlocked(gateProfile);
        buildUi(account);
        setupWebView(webView);
        rebuildTabStrip();

        Store.saveState(this, slot(), null, null, System.currentTimeMillis());

        // No-reload: restore the WebView back-stack when the system kept
        // instance state; only load a URL into a blank WebView (cold start
        // or process death), never reload a live page on return/switch.
        boolean restored = false;
        if (profileGatePending) {
            if (webView != null) webView.setVisibility(View.GONE);
            ProfileLockUi.check(this, gateProfile, () -> {
                profileGatePending = false;
                if (webView != null) {
                    webView.setVisibility(View.VISIBLE);
                    TabState.Tab at = tabState == null ? null
                            : tabState.active();
                    loadUrlWithSandboxHeaders(webView, at != null
                            ? at.url
                            : Store.homeUrlForSlot(this, slot()));
                }
            });
        } else if (savedInstanceState != null) {
            try {
                restored = webView.restoreState(savedInstanceState) != null
                        && webView.getUrl() != null;
            } catch (Exception ignored) {
            }
        }
        if (!profileGatePending && !restored
                && webView.getUrl() == null) {
            // 1 account = 1 Muse: reopen this account's last page.
            // This is the ONLY loadUrl on entry: cold start / process
            // death. Warm return/switch never reloads (onResume).
            TabState.Tab activeTab = tabState == null ? null
                    : tabState.active();
            String startUrl = activeTab != null
                    ? activeTab.url
                    : Store.homeUrlForSlot(this, slot());
            pendingDraft = Store.loadDraft(this, slot());
            // 1.9.13: when this account has a proxy, the first
            // load waits for ProxyController's callback so the
            // very first request already goes via the proxy
            // (4s safety fallback so a stuck callback can never
            // leave a blank account).
            Sandbox.Config coldCfg = sandboxCfg;
            if (SandboxProxy.needsWait(coldCfg)) {
                final boolean[] loaded = {false};
                Runnable firstLoad = () -> {
                    if (loaded[0]) return;
                    loaded[0] = true;
                    loadUrlWithSandboxHeaders(webView, startUrl);
                };
                SandboxProxy.apply(coldCfg,
                        () -> webView.post(firstLoad));
                webView.postDelayed(firstLoad, 4000);
            } else {
                loadUrlWithSandboxHeaders(webView, startUrl);
            }
            Perf.log(getFilesDir(), "cold-load acc" + slot(),
                    System.currentTimeMillis() - createdAtMs);
        }

        registerCloseReceiver();
        // Predictive/gesture back (API 33+): same instant history path,
        // never finish/reload the warm account task.
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    this::goBackInstant);
        }
        updateBackState();
        handleRetryDownloadIntent(getIntent());
    }

    /** Download-error notification tap: retry in this account process
     *  (correct cookies), as a background download with chip. */
    private void handleRetryDownloadIntent(Intent intent) {
        if (intent == null) return;
        String url = intent.getStringExtra(Notify.EXTRA_RETRY_URL);
        if (url == null || url.isEmpty()) return;
        intent.removeExtra(Notify.EXTRA_RETRY_URL);
        String name = intent.getStringExtra(Notify.EXTRA_RETRY_NAME);
        intent.removeExtra(Notify.EXTRA_RETRY_NAME);
        startManualDownload(webView, url, name, null, null);
    }

    /**
     * Compact chrome only: account tab strip (Muse logo avatar + name of
     * every account) + small menu button. No app-name bar, no header
     * buttons — the web page gets the space. 1 account = 1 Muse.
     */
    private void buildUi(Store.Account account) {
        Ui.applyWindowChrome(this);
        LinearLayout root = new LinearLayout(this);
        rootLayout = root;
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));

        LinearLayout bar = new LinearLayout(this);
        barLayout = bar;
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(Ui.surface(this));
        bar.setElevation(Ui.dp(this, 3));

        // Avatar row: accounts on top, tap to switch instantly.
        LinearLayout avatarRow = new LinearLayout(this);
        avatarRow.setOrientation(LinearLayout.HORIZONTAL);
        avatarRow.setGravity(Gravity.CENTER_VERTICAL);
        avatarRow.setPadding(Ui.dp(this, 6), Ui.dp(this, 3),
                Ui.dp(this, 4), Ui.dp(this, 4));
        stripScroll = new HorizontalScrollView(this);
        stripScroll.setHorizontalScrollBarEnabled(false);
        stripScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        stripBox = new LinearLayout(this);
        stripBox.setOrientation(LinearLayout.HORIZONTAL);
        stripBox.setGravity(Gravity.CENTER_VERTICAL);
        stripScroll.addView(stripBox);
        avatarRow.addView(stripScroll, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // 1.9.5 compact top bar: account strip + Tải lại + Menu only.
        // Quay lại / Thêm removed to give the strip (and Muse names)
        // the space: system/gesture back still goes back instantly
        // (goBackInstant), adding an account lives in
        // Menu -> Tài khoản -> Thêm tài khoản (first row).
        LinearLayout reload = Ui.iconButton(this, R.drawable.ic_refresh,
                "Tải lại", Ui.text(this), v -> reloadCurrent());
        reloadButton = reload;
        reloadIcon = reload.getChildCount() > 0 ? reload.getChildAt(0) : null;
        avatarRow.addView(reload);
        if (reloading) startReloadSpin();
        avatarRow.addView(Ui.iconButton(this, R.drawable.ic_more, "Menu",
                Ui.text(this), v -> showMenu()));
        bar.addView(avatarRow);
        // 1.9.14 compact tab strip for THIS account: initial +
        // title + close per tab, + opens a new tab (cap 8).
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setGravity(Gravity.CENTER_VERTICAL);
        tabRow.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 4),
                Ui.dp(this, 4));
        tabStripScroll = new HorizontalScrollView(this);
        tabStripScroll.setHorizontalScrollBarEnabled(false);
        tabStripScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        tabStripBox = new LinearLayout(this);
        tabStripBox.setOrientation(LinearLayout.HORIZONTAL);
        tabStripBox.setGravity(Gravity.CENTER_VERTICAL);
        tabStripScroll.addView(tabStripBox);
        tabRow.addView(tabStripScroll, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabRow.addView(Ui.iconButton(this, R.drawable.ic_plus,
                "Thẻ mới", Ui.text(this),
                v -> newTab(Store.HOME_URL)));
        bar.addView(tabRow);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.accent(this)));
        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 2)));

        // Content fills the rest. Panels overlay content only; the warm
        // WebViews stay alive underneath, switching never reloads.
        contentBox = new FrameLayout(this);
        // Reuse warm tab views across chrome rebuilds (theme):
        // only the active tab is visible, others stay hidden.
        if (tabState == null) tabState = Store.loadTabs(this, slot());
        TabState.Tab activeTab = tabState.active();
        webView = activeTab == null ? null
                : tabViews.get(activeTab.id);
        if (webView == null) {
            webView = new WebView(this);
            if (activeTab != null) {
                tabViews.put(activeTab.id, webView);
                activeTab.loaded = true;
            }
        }
        for (java.util.Map.Entry<String, WebView> e
                : tabViews.entrySet()) {
            WebView v = e.getValue();
            ViewGroup parent = (ViewGroup) v.getParent();
            if (parent != null) parent.removeView(v);
            v.setVisibility(v == webView
                    ? View.VISIBLE : View.GONE);
            contentBox.addView(v, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (webView.getParent() == null) {
            contentBox.addView(webView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        panelBox = new LinearLayout(this);
        panelBox.setOrientation(LinearLayout.VERTICAL);
        panelBox.setBackgroundColor(Ui.bg(this));
        panelBox.setVisibility(View.GONE);
        contentBox.addView(panelBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(contentBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        rebuildStrip();
        adaptWindow();
        updateTaskDescription();
    }

    private void rebuildThemeButton() {}

    /**
     * Flip light/dark without recreating the activity: only the chrome
     * is rebuilt/recoloured, the warm WebView, page and draft are
     * untouched (no reload).
     */
    private void toggleThemeInPlace() {
        Ui.toggleTheme(this);
        Ui.applyWindowChrome(this);
        if (rootLayout != null) rootLayout.setBackgroundColor(Ui.bg(this));
        if (barLayout != null) barLayout.setBackgroundColor(Ui.surface(this));
        if (panelBox != null) panelBox.setBackgroundColor(Ui.bg(this));
        if (progress != null) {
            progress.setProgressTintList(
                    android.content.res.ColorStateList.valueOf(Ui.accent(this)));
        }
        Store.Account account = Store.loadAccount(this, slot());
        // buildUi reuses every warm tab WebView (1.9.14), so page/
        // scroll/draft of all tabs survive the theme flip.
        buildUi(account);
        rebuildTabStrip();
        if (panelIndex != 0) showPanel(panelIndex);
    }

    private void updateBrandSub() {}

    /**
     * Reload the current tab/account in place. Same WebView/profile, so
     * the signed-in session is preserved; the composer draft is captured
     * first and restored after the reload if the page comes back empty.
     * Tapping again while loading stops the load (browser convention).
     */
    private void reloadCurrent() {
        final WebView target = popupView != null ? popupView : webView;
        if (target == null || reloadPending) return;
        if (reloading) {
            try { target.stopLoading(); } catch (Exception ignored) {}
            setReloading(false);
            return;
        }
        reloadPending = true;
        setReloading(true);
        try { CookieManager.getInstance().flush(); } catch (Exception ignored) {}
        final boolean[] done = {false};
        Runnable go = () -> {
            if (done[0]) return;
            done[0] = true;
            reloadPending = false;
            try {
                String url = target.getUrl();
                if (url == null || "about:blank".equals(url)) {
                    loadUrlWithSandboxHeaders(target,
                            Store.homeUrlForSlot(this, slot()));
                } else {
                    target.reload();
                }
            } catch (Exception ignored) { setReloading(false); }
        };
        if (target != webView) { go.run(); return; }
        // Capture the draft before reloading; restoreDraftOnce puts it
        // back on page-finished only when the composer is empty, so a
        // draft the site itself restored is never overwritten/duplicated.
        String script = "(function(){"
                + "var nodes=document.querySelectorAll('textarea,[contenteditable=\"true\"],[role=\"textbox\"]');"
                + "var best='';"
                + "for(var i=0;i<nodes.length;i++){var el=nodes[i];"
                + "var v=(el.value!==undefined?el.value:(el.innerText||''))||'';"
                + "if(v.trim().length>best.trim().length)best=v;}"
                + "return best;})();";
        try {
            target.evaluateJavascript(script, value -> {
                try {
                    if (value != null && !"null".equals(value)) {
                        String draft = new org.json.JSONTokener(value)
                                .nextValue().toString();
                        if (!draft.trim().isEmpty()) {
                            pendingDraft = draft;
                            Store.saveDraft(this, slot(), draft);
                        }
                    }
                } catch (Exception ignored) {}
                go.run();
            });
            // Never let a hung page block the reload button.
            target.postDelayed(go, 700);
        } catch (Exception e) {
            go.run();
        }
    }

    private void setReloading(boolean loading) {
        reloading = loading;
        if (reloadButton != null) {
            reloadButton.setContentDescription(
                    loading ? "Đang tải, bấm để dừng" : "Tải lại");
        }
        if (loading) startReloadSpin(); else stopReloadSpin();
    }

    private void startReloadSpin() {
        if (reloadIcon == null) return;
        stopReloadSpin();
        reloadSpin = android.animation.ObjectAnimator.ofFloat(
                reloadIcon, View.ROTATION, reloadIcon.getRotation(),
                reloadIcon.getRotation() + 360f);
        reloadSpin.setDuration(750);
        reloadSpin.setRepeatCount(
                android.animation.ValueAnimator.INFINITE);
        reloadSpin.setInterpolator(
                new android.view.animation.LinearInterpolator());
        reloadSpin.start();
    }

    private void stopReloadSpin() {
        if (reloadSpin != null) { reloadSpin.cancel(); reloadSpin = null; }
        if (reloadIcon != null) reloadIcon.setRotation(0f);
    }

    private void scanTokenUsage() { scanTokenUsage(false, null); }

    /**
     * Read remaining-token % from the page (Usage dialog signature,
     * chrome, embedded payload) and cache it per account. The number
     * only exists in Settings -> General -> Usage, so a plain chat
     * page usually yields -1 and the cached value stays on the badge.
     */
    /**
     * Automatic background token read (1.9.5): scheduled on account
     * open/switch (onResume), page finish and bounded retry after a
     * failure. Never navigates, reloads or opens Settings; the DOM
     * scan runs first, then the subscription-action fetch, whose
     * result arrives via the MuseLEHA.tokenPercent bridge (armed
     * only while this fetch is in flight) with polling as fallback.
     * A value younger than 5 minutes is reused as-is; failures back
     * off 20s -> 60s -> 3min and then wait for the next open/switch,
     * so there is no polling/reload loop.
     */
    private long tokenCooldownUntil;
    private long tokenScanStartedAt;

    private void scheduleTokenScan(long delayMs) {
        if (webView == null) return;
        if (Store.isOff(this, slot())) return; // Off: no background read
        // Brand-new account on the login page: no token read
        // competing with first load (1.9.6 deep-scanned +
        // retried here). Starts once login data exists.
        if (!Store.hasLoginData(this, slot())) return;
        Store.State st = Store.loadState(this, slot());
        if (st.tokenPercent >= 0 && st.tokenAt > 0
                && System.currentTimeMillis() - st.tokenAt < 300000) {
            return;
        }
        webView.removeCallbacks(tokenRunnable);
        // 1.9.7: no fixed 900/1200ms delay -- light read starts as
        // soon as the page is ready (delayMs now 0 from callers).
        if (delayMs <= 0) webView.post(tokenRunnable);
        else webView.postDelayed(tokenRunnable, delayMs);
    }

    /** Page busy = loading or streaming: defer the light read. */
    private boolean pageBusyForToken() {
        return reloading;
    }

    private void scanTokenUsage(boolean force,
                                java.util.function.IntConsumer done) {
        if (webView == null) { if (done != null) done.accept(-1); return; }
        if (Store.isOff(this, slot())) {
            if (done != null) done.accept(-1);
            return;
        }
        if (tokenInFlight && !force) {
            if (done != null) done.accept(-2);
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && now < tokenCooldownUntil) return;
        if (!force && pageBusyForToken()) {
            // Defer until idle; cooldown prevents a retry storm.
            tokenCooldownUntil = now + 5000;
            webView.removeCallbacks(tokenRunnable);
            webView.postDelayed(tokenRunnable, 5000);
            return;
        }
        try {
            Store.State st = Store.loadState(this, slot());
            if (!force && st.tokenPercent >= 0 && st.tokenAt > 0
                    && now - st.tokenAt < 300000) {
                if (done != null) done.accept(st.tokenPercent);
                return;
            }
            tokenInFlight = true;
            tokenScanStartedAt = now;
            tokenArmedUntil = now + (force ? 120000 : 15000);
            boolean[] finished = {false};
            java.util.function.IntConsumer finish = pct -> {
                if (finished[0]) return;
                finished[0] = true;
                tokenInFlight = false;
                long dur = System.currentTimeMillis() - tokenScanStartedAt;
                AutoLog.add(this, slot(), "token",
                        "token scan " + (force ? "deep" : "light")
                        + " acc" + slot() + " " + dur + "ms "
                        + (tokenDiag.isEmpty() ? "" : tokenDiag + " ")
                        + (pct >= 0 ? "weekly=" + pct + "%" : "unknown"));
                if (pct >= 0) {
                    tokenFailures = 0;
                    tokenCooldownUntil = 0;
                } else if (!force) {
                    // Auto: cooldown only. No 20/60/180s retry chain,
                    // no deep scan -- next open/switch tries light again.
                    tokenFailures++;
                    tokenCooldownUntil = System.currentTimeMillis()
                            + Math.min(300000, 30000L * tokenFailures);
                }
                if (done != null) done.accept(pct);
            };
            if (!force) {
                // LIGHT: existing payload + one cached-action POST.
                webView.evaluateJavascript(TokenUsage.LIGHT_START_SCRIPT,
                        v -> pollLightToken(10, finish));
                return;
            }
            // MANUAL deep scan ("Làm mới % token") only.
            webView.evaluateJavascript(TokenUsage.SCRIPT, value -> {
                int pct = parseJsInt(value);
                if (pct >= 0 && pct <= 100) {
                    tokenDiag = "nguồn: Usage trên trang";
                    saveTokenPct(pct);
                    readMetersThen(() -> finish.accept(pct));
                    return;
                }
                if (webView == null) { finish.accept(-1); return; }
                webView.evaluateJavascript(TokenUsage.FETCH_START_SCRIPT,
                        v -> pollFetchToken(56, finish));
            });
        } catch (Exception e) {
            tokenInFlight = false;
            if (done != null) done.accept(-1);
        }
    }

    private void pollLightToken(int triesLeft,
                                java.util.function.IntConsumer done) {
        if (webView == null) { if (done != null) done.accept(-1); return; }
        webView.postDelayed(() -> {
            if (webView == null) { if (done != null) done.accept(-1); return; }
            webView.evaluateJavascript(TokenUsage.METERS_SCRIPT, value -> {
                String json = parseJsString(value);
                if (json != null && !json.isEmpty()) {
                    int pct = saveTokenMetersJson(json);
                    fetchTokenDiag(() -> {
                        if (done != null) done.accept(pct);
                    });
                } else if (!tokenInFlight) {
                    // Bridge already delivered meters.
                    fetchTokenDiag(() -> {
                        if (done != null) done.accept(
                                Store.loadState(this, slot()).tokenPercent);
                    });
                } else if (triesLeft > 1) {
                    pollLightToken(triesLeft - 1, done);
                } else {
                    fetchTokenDiag(() -> {
                        if (done != null) done.accept(-1);
                    });
                }
            });
        }, 300);
    }

    private String parseJsString(String value) {
        try {
            Object v = new org.json.JSONTokener(value).nextValue();
            return v instanceof String ? (String) v : null;
        } catch (Exception ignored) { return null; }
    }

    /** Save meters JSON; returns weekly pct or -1. Unknown meters
     *  never erase stored values (Store.saveTokenMeters). */
    private int saveTokenMetersJson(String json) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            int weekly = o.optInt("weekly", -1);
            int additional = o.optInt("additional", -1);
            boolean unlim = o.optBoolean("additionalUnlimited", false);
            String left = o.optString("additionalLeft", "");
            Store.State before = Store.loadState(this, slot());
            Store.saveTokenMeters(this, slot(), weekly, additional,
                    unlim, left);
            Store.State after = Store.loadState(this, slot());
            if (before.tokenPercent != after.tokenPercent
                    || before.tokenAdditionalPercent
                            != after.tokenAdditionalPercent
                    || before.tokenAdditionalUnlimited
                            != after.tokenAdditionalUnlimited) {
                rebuildStrip();
            }
            return after.tokenPercent;
        } catch (Exception e) { return -1; }
    }

    private void readMetersThen(Runnable then) {
        if (webView == null) { then.run(); return; }
        webView.evaluateJavascript(TokenUsage.METERS_SCRIPT, value -> {
            String json = parseJsString(value);
            if (json != null && !json.isEmpty()) saveTokenMetersJson(json);
            then.run();
        });
    }

    private int parseJsInt(String value) {
        try {
            Object v = new org.json.JSONTokener(value).nextValue();
            return v instanceof Number ? ((Number) v).intValue() : -1;
        } catch (Exception ignored) { return -1; }
    }

    private void saveTokenPct(int pct) {
        boolean changed = pct != Store.loadState(this, slot()).tokenPercent;
        Store.saveToken(this, slot(), pct);
        if (changed) rebuildStrip();
    }

    private void pollFetchToken(int triesLeft,
                                java.util.function.IntConsumer done) {
        if (webView == null) { if (done != null) done.accept(-1); return; }
        webView.postDelayed(() -> {
            if (webView == null) { if (done != null) done.accept(-1); return; }
            webView.evaluateJavascript(TokenUsage.FETCH_POLL_SCRIPT, value -> {
                int pct = parseJsInt(value);
                if (pct < 0 && !tokenInFlight) {
                    // Bridge already delivered the result.
                    fetchTokenDiag(() -> {
                        if (done != null) done.accept(
                                Store.loadState(this, slot()).tokenPercent);
                    });
                    return;
                }
                if (pct >= 0 && pct <= 100) {
                    saveTokenPct(pct);
                    fetchTokenDiag(() -> {
                        if (done != null) done.accept(pct);
                    });
                } else if (pct == -2 && triesLeft > 1) {
                    pollFetchToken(triesLeft - 1, done);
                } else {
                    fetchTokenDiag(() -> {
                        if (done != null) done.accept(-1);
                    });
                }
            });
        }, 500);
    }

    /** Read last fetch diagnostics into tokenDiag (menu/toast). */
    private void fetchTokenDiag(Runnable then) {
        if (webView == null) { then.run(); return; }
        webView.evaluateJavascript(TokenUsage.DIAG_SCRIPT, value -> {
            try {
                Object v = new org.json.JSONTokener(value).nextValue();
                if (v instanceof String && !((String) v).isEmpty()) {
                    org.json.JSONObject d =
                            new org.json.JSONObject((String) v);
                    if (d.optBoolean("ok")) {
                        tokenDiag = "nguồn: " + d.optString("source", "nền")
                                + (d.optInt("scanned") > 0
                                    ? " · quét " + d.optInt("scanned")
                                        + " chunk" : "");
                    } else {
                        StringBuilder sb = new StringBuilder(
                                d.optString("reason", "chưa đọc được"));
                        if (d.optInt("scanned") > 0) {
                            sb.append(" · quét ")
                              .append(d.optInt("scanned")).append(" chunk");
                        }
                        org.json.JSONArray st = d.optJSONArray("statuses");
                        if (st != null && st.length() > 0) {
                            sb.append(" · HTTP ");
                            for (int i = Math.max(0, st.length() - 4);
                                 i < st.length(); i++) {
                                if (i > Math.max(0, st.length() - 4)) {
                                    sb.append(",");
                                }
                                sb.append(st.optInt(i));
                            }
                        }
                        tokenDiag = sb.toString();
                    }
                }
            } catch (Exception ignored) {}
            then.run();
        });
    }

    /**
     * Manual token refresh: scan now; if the Usage meter is not on
     * the page, open Settings -> General in this account's session
     * (user-initiated) and poll briefly. Honest toast either way;
     * the dialog is left open so the user can read Usage directly.
     */
    private void refreshTokenUsage() {
        tokenFailures = 0;
        scanTokenUsage(true, pct -> {
            if (pct >= 0) {
                Toast.makeText(this, "Token còn lại " + pct + "%",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            if (webView == null) return;
            Toast.makeText(this, "Chưa đọc được nền"
                    + (tokenDiag.isEmpty() ? "" : ": " + tokenDiag)
                    + ". Đang mở Settings → General → Usage…",
                    Toast.LENGTH_LONG).show();
            webView.evaluateJavascript(TokenUsage.OPEN_USAGE_SCRIPT,
                    value -> pollTokenUsage(6));
        });
    }

    private void pollTokenUsage(int triesLeft) {
        if (webView == null) return;
        webView.postDelayed(() -> scanTokenUsage(true, pct -> {
            if (pct >= 0) {
                Toast.makeText(this, "Token còn lại " + pct + "%",
                        Toast.LENGTH_LONG).show();
            } else if (triesLeft > 1) {
                pollTokenUsage(triesLeft - 1);
            } else {
                Toast.makeText(this, "Chưa đọc được % token"
                        + (tokenDiag.isEmpty() ? "" : ": " + tokenDiag)
                        + ". Mở Settings → General → Usage để xem trực tiếp.",
                        Toast.LENGTH_LONG).show();
            }
        }), 1500);
    }

    /** Apply a sleep mode: background off both modes, session
     *  kept; wake restores exactly, no re-login. */
    private void applySleepMode(Store.Account a, int mode) {
        a.setSleepMode(mode);
        Store.saveAccount(this, a);
        if (a.sleeping()) {
            Scheduler.stopKeepAlive(this, a.slot);
            if (a.slot == slot() && webView != null) {
                webView.removeCallbacks(tokenRunnable);
                // 1.9.14: hibernation sleeps ALL tabs; wake
                // restores the active tab (list persisted).
                syncActiveTabFromView();
                if (tabState != null) {
                    tabState = TabState.sleepAll(tabState);
                    persistTabs();
                }
                for (WebView v : tabViews.values()) {
                    AutoEngine.setPageActive(v, false);
                    try { v.onPause(); } catch (Exception ignored) {}
                }
            }
        }
        if (a.slot == slot() && webView != null && bridge != null) {
            AutoEngine.attachAndInject(webView, bridge, slot());
        }
        rebuildStrip();
        if (a.sleeping() && a.slot == slot()) {
            // Own account asleep: leave its page for an awake one
            // (WebView/process not kept loaded while sleeping).
            for (Store.Account other : Store.orderedAccounts(this)) {
                if (other.used() && !other.sleeping()
                        && other.slot != slot()) {
                    Store.openSlot(this, other.slot);
                    break;
                }
            }
        }
    }

    private void wakeDialog(final Store.Account a) {
        new android.app.AlertDialog.Builder(this)
                .setTitle(a.displayName() + " đang ngủ đông")
                .setMessage(a.sleepLabel()
                        + " · vẫn đăng nhập, chạy nền đang tắt.")
                .setPositiveButton("Đánh thức", (d, w) -> {
                    applySleepMode(a, 0);
                    if (a.slot != slot()) Store.openSlot(this, a.slot);
                })
                .setNegativeButton("Để ngủ tiếp", null)
                .show();
    }

    // ---------- 1.9.14 tabs within this account ----------

    private void persistTabs() {
        if (tabState != null) Store.saveTabs(this, slot(), tabState);
    }

    private void syncActiveTabFromView() {
        if (tabState == null || webView == null) return;
        TabState.Tab t = tabState.active();
        if (t == null) return;
        String url = webView.getUrl();
        if (url != null && url.startsWith("http")) t.url = url;
        String title = webView.getTitle();
        if (title != null && !title.trim().isEmpty()) t.title = title;
    }

    private boolean activeIncognito() {
        return tabState != null && tabState.active() != null
                && tabState.active().incognito;
    }

    /** Persist last URL/title — never for an incognito tab. */
    private void saveStateGuarded(String url, String title) {
        if (activeIncognito()) return;
        Store.saveState(this, slot(), url, title, 0);
    }

    private String incognitoProfileName() {
        return "incognito-" + Store.suffix(slot());
    }

    private WebView ensureTabView(TabState.Tab tab, boolean load) {
        WebView v = tabViews.get(tab.id);
        if (v != null) return v;
        v = new WebView(this);
        if (tab.incognito) {
            // Isolated Chromium profile for incognito tabs where
            // the WebView provider supports multi-profile; wiped
            // on close/burn. Unsupported: no-cache + honest note,
            // cookies then share the account profile (stated).
            if (Burn.multiProfileSupported()) {
                try {
                    WebViewCompat.setProfile(v, incognitoProfileName());
                } catch (Exception ignored) {}
            } else {
                Toast.makeText(this, "Máy này chưa hỗ trợ hồ sơ ẩn "
                        + "danh riêng — thẻ ẩn danh chỉ tắt bộ nhớ đệm, "
                        + "cookie vẫn chung tài khoản",
                        Toast.LENGTH_LONG).show();
            }
        }
        tabViews.put(tab.id, v);
        v.setVisibility(View.GONE);
        if (contentBox != null) {
            int idx = panelBox == null ? contentBox.getChildCount()
                    : contentBox.indexOfChild(panelBox);
            contentBox.addView(v, Math.max(0, idx),
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        }
        setupWebView(v);
        if (tab.incognito) {
            try {
                v.getSettings().setCacheMode(
                        WebSettings.LOAD_NO_CACHE);
            } catch (Exception ignored) {}
        }
        if (load) {
            tab.loaded = true;
            loadUrlWithSandboxHeaders(v, tab.url);
        }
        return v;
    }

    private void switchTab(String tabId) {
        if (tabState == null) return;
        TabState.Result r = TabState.switchTo(tabState, tabId);
        if (!r.ok) return;
        syncActiveTabFromView();
        WebView old = webView;
        if (old != null && old != tabViews.get(tabId)) {
            // Background tab: automation/token/auto-approve stop
            // (page-active off + timers paused). Downloads from a
            // background tab still notify via the download
            // listener; nothing auto-approves silently back there.
            AutoEngine.setPageActive(old, false);
            try { old.onPause(); } catch (Exception ignored) {}
            old.setVisibility(View.GONE);
        }
        tabState = r.state;
        TabState.Tab tab = tabState.active();
        boolean lazy = tabViews.get(tab.id) == null;
        webView = ensureTabView(tab, lazy);
        webView.setVisibility(View.VISIBLE);
        try { webView.onResume(); } catch (Exception ignored) {}
        AutoEngine.setPageActive(webView, true);
        injectPageScripts(webView, true);
        persistTabs();
        rebuildTabStrip();
        updateBackState();
        scheduleTokenScan(0);
    }

    private void newTab(String url) {
        if (tabState == null) tabState = Store.loadTabs(this, slot());
        syncActiveTabFromView();
        TabState.Result r = TabState.add(tabState, url);
        if (!r.ok) {
            Toast.makeText(this, r.error, Toast.LENGTH_LONG).show();
            return;
        }
        WebView old = webView;
        if (old != null) {
            AutoEngine.setPageActive(old, false);
            try { old.onPause(); } catch (Exception ignored) {}
            old.setVisibility(View.GONE);
        }
        tabState = r.state;
        webView = ensureTabView(r.tab, true);
        webView.setVisibility(View.VISIBLE);
        persistTabs();
        rebuildTabStrip();
        updateBackState();
    }

    private void newIncognitoTab(String url) {
        if (tabState == null) tabState = Store.loadTabs(this, slot());
        syncActiveTabFromView();
        TabState.Result r = TabState.addIncognito(tabState, url);
        if (!r.ok) {
            Toast.makeText(this, r.error, Toast.LENGTH_LONG).show();
            return;
        }
        WebView old = webView;
        if (old != null) {
            AutoEngine.setPageActive(old, false);
            try { old.onPause(); } catch (Exception ignored) {}
            old.setVisibility(View.GONE);
        }
        tabState = r.state;
        webView = ensureTabView(r.tab, true);
        webView.setVisibility(View.VISIBLE);
        persistTabs(); // incognito tab itself is not persisted
        rebuildTabStrip();
        updateBackState();
        Toast.makeText(this, "Thẻ ẩn danh · đóng thẻ là xoá dữ liệu "
                + "của thẻ này", Toast.LENGTH_SHORT).show();
    }

    private void tabActionsDialog(final TabState.Tab tab) {
        String[] labels = {
                tab.pinned ? "Bỏ ghim thẻ" : "Ghim thẻ",
                "Đặt nhóm thẻ",
                "Thẻ ẩn danh mới",
                "Đóng thẻ"};
        int[] icons = {R.drawable.ic_star, R.drawable.ic_layers,
                R.drawable.ic_eye, R.drawable.ic_x};
        Ui.choiceSheet(this, R.drawable.ic_layers,
                "Thẻ: " + tab.label(), labels, icons, -1, which -> {
                    if (which == 0) {
                        TabState.Result r = TabState.setPinned(
                                tabState, tab.id, !tab.pinned);
                        if (r.ok) {
                            tabState = r.state;
                            persistTabs();
                            rebuildTabStrip();
                        }
                    } else if (which == 1) {
                        groupTabDialog(tab);
                    } else if (which == 2) {
                        newIncognitoTab(Store.HOME_URL);
                    } else {
                        closeTab(tab.id);
                    }
                });
    }

    private void groupTabDialog(final TabState.Tab tab) {
        final EditText input = dialogInput("Tên nhóm (trống = bỏ nhóm)",
                tab.group);
        Ui.sheet(this, R.drawable.ic_layers, "Nhóm thẻ", null,
                dialogBox(input), java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_check, "Lưu nhóm", () -> {
                            TabState.Result r = TabState.setGroup(
                                    tabState, tab.id,
                                    input.getText().toString());
                            if (r.ok) {
                                tabState = r.state;
                                persistTabs();
                                rebuildTabStrip();
                            }
                        })));
    }

    private void closeTab(String tabId) {
        if (tabState == null) return;
        syncActiveTabFromView();
        boolean wasActive = tabId.equals(tabState.activeId);
        boolean wasIncognito = false;
        for (TabState.Tab t : tabState.tabs) {
            if (t.id.equals(tabId)) wasIncognito = t.incognito;
        }
        TabState.Result r = TabState.close(tabState, tabId);
        if (!r.ok) {
            Toast.makeText(this, r.error, Toast.LENGTH_SHORT).show();
            return;
        }
        WebView v = tabViews.remove(tabId);
        if (v != null) {
            ViewGroup parent = (ViewGroup) v.getParent();
            if (parent != null) parent.removeView(v);
            try { v.stopLoading(); v.destroy(); }
            catch (Exception ignored) {}
        }
        tabState = r.state;
        if (wasActive) {
            TabState.Tab tab = tabState.active();
            boolean lazy = tabViews.get(tab.id) == null;
            webView = ensureTabView(tab, lazy);
            webView.setVisibility(View.VISIBLE);
            try { webView.onResume(); } catch (Exception ignored) {}
            AutoEngine.setPageActive(webView, true);
        }
        if (wasIncognito) {
            boolean anyLeft = false;
            for (TabState.Tab t : tabState.tabs) {
                if (t.incognito) anyLeft = true;
            }
            if (!anyLeft) Burn.burnIncognitoProfile(
                    incognitoProfileName());
        }
        persistTabs();
        rebuildTabStrip();
        updateBackState();
    }

    /** Compact tab strip: initial + title + close, active ringed. */
    private void rebuildTabStrip() {
        if (tabStripBox == null || tabState == null) return;
        tabStripBox.removeAllViews();
        java.util.List<TabState.Tab> stripTabs =
                new ArrayList<>(tabState.tabs);
        stripTabs.sort((a, b) -> {
            int c = Boolean.compare(b.pinned, a.pinned);
            if (c != 0) return c;
            String ga = a.group == null ? "" : a.group;
            String gb = b.group == null ? "" : b.group;
            if (ga.isEmpty() != gb.isEmpty()) {
                return ga.isEmpty() ? 1 : -1;
            }
            return ga.compareToIgnoreCase(gb);
        });
        for (final TabState.Tab tab : stripTabs) {
            boolean active = tab.id.equals(tabState.activeId);
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(Ui.dp(this, 8), Ui.dp(this, 4),
                    Ui.dp(this, 2), Ui.dp(this, 4));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, Ui.dp(this, 6), 0);
            chip.setLayoutParams(lp);
            chip.setBackground(Ui.boundedRipple(this,
                    active ? Ui.accentSoft(this)
                            : android.graphics.Color.TRANSPARENT, 12));
            chip.setClickable(true);
            chip.setContentDescription("Thẻ " + tab.label()
                    + (active ? ", đang mở" : ""));
            TextView initial = Ui.label(this, tab.initial(), 11,
                    active ? Ui.accent(this) : Ui.muted(this), true);
            chip.addView(initial);
            String tabLabel = (tab.pinned ? "📌 " : "")
                    + (tab.incognito ? "Ẩn danh · " : "")
                    + (tab.group != null && !tab.group.isEmpty()
                            ? tab.group + " · " : "")
                    + tab.label();
            TextView title = Ui.label(this, tabLabel, 12,
                    active ? Ui.text(this) : Ui.muted(this), active);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setMaxWidth(Ui.dp(this, 120));
            title.setPadding(Ui.dp(this, 5), 0, Ui.dp(this, 2), 0);
            chip.addView(title);
            if (!tab.pinned) {
                chip.addView(Ui.iconButton(this, R.drawable.ic_x,
                        "Đóng thẻ", Ui.muted(this),
                        v -> closeTab(tab.id)));
            }
            chip.setOnClickListener(v -> switchTab(tab.id));
            chip.setOnLongClickListener(v -> {
                tabActionsDialog(tab);
                return true;
            });
            tabStripBox.addView(chip);
        }
    }

    /** Avatar strip: used accounts (+ current), active ringed with name. */
    private void rebuildStrip() {
        if (stripBox == null) return;
        stripKey = Store.accountsMtime(this) * 31 + slot()
                + (compactWindow ? 1 : 0)
                + Store.tokenStateKey(this);
        stripBox.removeAllViews();
        activeItem = null;
        java.util.List<Store.Account> stripAccounts =
                Store.orderedAccounts(this);
        java.util.List<Store.Account> visible = new ArrayList<>();
        for (Store.Account a : stripAccounts) {
            if (!a.used() && a.slot != slot()) continue;
            // Hibernate-hidden accounts leave the strip; gray
            // hibernation stays visible fully grayscale (1.9.11).
            // Both stay in management with easy wake, login kept.
            if (a.hiddenSleep() && a.slot != slot()) continue;
            visible.add(a);
        }
        // 1.9.14: strip grouped by Hồ sơ with a compact header
        // per profile (only when >1 profile has visible accounts).
        java.util.Map<Integer, String> assign =
                new java.util.LinkedHashMap<>();
        java.util.List<Integer> order = new ArrayList<>();
        java.util.Map<Integer, Store.Account> bySlot =
                new java.util.HashMap<>();
        for (Store.Account a : visible) {
            assign.put(a.slot, a.profileId);
            order.add(a.slot);
            bySlot.put(a.slot, a);
        }
        java.util.List<Profiles.Profile> profiles =
                Store.loadProfiles(this);
        java.util.Map<String, java.util.List<Integer>> groups =
                Profiles.groupSlots(profiles, assign, order);
        boolean showHeaders = groups.size() > 1;
        for (java.util.Map.Entry<String,
                java.util.List<Integer>> g : groups.entrySet()) {
            if (showHeaders) {
                LinearLayout head = new LinearLayout(this);
                head.setOrientation(LinearLayout.VERTICAL);
                head.setGravity(Gravity.CENTER);
                head.setPadding(Ui.dp(this, 6), Ui.dp(this, 2),
                        Ui.dp(this, 2), 0);
                TextView label = Ui.label(this,
                        Profiles.byId(profiles, g.getKey()).name,
                        10, Ui.muted(this), true);
                label.setSingleLine(true);
                label.setMaxWidth(Ui.dp(this, 72));
                label.setEllipsize(
                        android.text.TextUtils.TruncateAt.END);
                head.addView(label);
                stripBox.addView(head);
            }
            for (Integer slotId : g.getValue()) {
                Store.Account a = bySlot.get(slotId);
                View item = avatarItem(a);
                stripBox.addView(item);
                if (a.slot == slot()) activeItem = item;
            }
        }
        if (activeItem != null) {
            stripScroll.post(() -> {
                int x = activeItem.getLeft() - Ui.dp(this, 16);
                stripScroll.smoothScrollTo(Math.max(0, x), 0);
            });
        }
    }

    private View avatarItem(final Store.Account a) {
        boolean active = a.slot == slot();
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4), 0);
        item.setMinimumWidth(Ui.dp(this, compactWindow ? 60 : 64));
        item.setClipToOutline(false); item.setClipChildren(false); item.setClipToPadding(false);
        item.setBackground(Ui.boundedRipple(this,
                active ? Ui.accentSoft(this) : android.graphics.Color.TRANSPARENT, 14));
        item.setClickable(true);
        item.setFocusable(true);
        item.setTag(a.slot);
        Store.State aState = Store.loadState(this, a.slot);
        item.setContentDescription(a.displayName()
                + (a.sleeping() ? ". " + a.sleepLabel()
                        + ", chạm để đánh thức" : "")
                + (TokenUsage.hasAdditional(
                        aState.tokenAdditionalPercent,
                        aState.tokenAdditionalUnlimited)
                        ? ". Token bổ sung còn "
                                + TokenUsage.additionalLabel(
                                        aState.tokenAdditionalPercent,
                                        aState.tokenAdditionalUnlimited)
                        : "")
                + (aState.tokenPercent >= 0
                        ? ". Hạn mức tuần còn "
                                + TokenUsage.label(aState.tokenPercent)
                        : "")
                + ". Giữ lâu rồi kéo để sắp xếp");

        FrameLayout frame = new FrameLayout(this);
        int frameSize = Ui.dp(this, compactWindow ? 54 : 58); frame.setClipChildren(false); frame.setClipToPadding(false);
        frame.setLayoutParams(new LinearLayout.LayoutParams(frameSize, frameSize));
        int avSize = compactWindow ? 27 : 30;
        View avatar = Ui.avatarView(this, a, avSize, 16);
        FrameLayout.LayoutParams avLp = new FrameLayout.LayoutParams(
                Ui.dp(this, avSize), Ui.dp(this, avSize), Gravity.CENTER);
        avatar.setLayoutParams(avLp);
        if (!active) avatar.setAlpha(0.82f);
        frame.addView(avatar);
        if (a.hasNote()) {
            View dot = new View(this);
            dot.setBackground(Ui.circle(Ui.accent(this)));
            int dotSize = Ui.dp(this, 9);
            FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(
                    dotSize, dotSize, Gravity.BOTTOM | Gravity.END);
            dotLp.gravity = Gravity.BOTTOM | Gravity.START;
            dotLp.setMargins(Ui.dp(this, 2), 0, 0, Ui.dp(this, 2));
            dot.setLayoutParams(dotLp);
            frame.addView(dot);
        }
        { // Badge rule 1.9.11: BOTH meters -> two badges,
          // additional FIRST; no additional -> single weekly;
          // additional-only -> single additional. No "--".
            int pct = aState.tokenPercent;
            boolean hasAdd = TokenUsage.hasAdditional(
                    aState.tokenAdditionalPercent,
                    aState.tokenAdditionalUnlimited);
            boolean hasWeekly = pct >= 0;
            boolean single = !(hasAdd && hasWeekly);
            int grayBadge = 0xFF9AA0A6;
            if (hasAdd) {
                TextView add = new TextView(this);
                add.setText(TokenUsage.additionalLabel(
                        aState.tokenAdditionalPercent,
                        aState.tokenAdditionalUnlimited));
                add.setTextSize(8.5f); add.setMinWidth(Ui.dp(this, 25));
                add.setTypeface(Ui.fontBold(this));
                add.setTextColor(android.graphics.Color.WHITE);
                add.setGravity(Gravity.CENTER);
                add.setPadding(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
                add.setBackground(Ui.pill(this, a.graySleep()
                        ? grayBadge : TokenUsage.ADDITIONAL_COLOR));
                FrameLayout.LayoutParams aLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 16),
                        Gravity.BOTTOM | (single
                                ? Gravity.CENTER_HORIZONTAL
                                : Gravity.START));
                add.setLayoutParams(aLp);
                frame.addView(add);
            }
            if (hasWeekly) {
                TextView badge = new TextView(this);
                badge.setText(TokenUsage.label(pct));
                badge.setTextSize(8.5f); badge.setMinWidth(Ui.dp(this, 27));
                badge.setTypeface(Ui.fontBold(this));
                badge.setTextColor(android.graphics.Color.WHITE);
                badge.setGravity(Gravity.CENTER);
                badge.setPadding(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
                badge.setBackground(Ui.pill(this, a.graySleep()
                        ? grayBadge : TokenUsage.levelColor(pct)));
                FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 16),
                        Gravity.BOTTOM | (single
                                ? Gravity.CENTER_HORIZONTAL
                                : Gravity.END));
                badge.setLayoutParams(bLp);
                frame.addView(badge);
            }
        }
        if (a.pinned) {
            android.widget.ImageView star = Ui.icon(this,
                    R.drawable.ic_star, Ui.accent(this), 13);
            star.setLayoutParams(new FrameLayout.LayoutParams(
                    Ui.dp(this, 13), Ui.dp(this, 13), Gravity.TOP | Gravity.END));
            frame.addView(star);
        }
        item.addView(frame);

        TextView name = new TextView(this);
        name.setText(a.displayName());
        name.setTextSize(10f);
        // Muse name always Inter Bold (active or not), full contrast.
        name.setTypeface(Ui.fontBold(this));
        name.setTextColor(a.graySleep() ? 0xFF9AA0A6
                : active ? Ui.accent(this) : Ui.text(this));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        name.setMaxWidth(Ui.dp(this, 72));
        name.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 2));
        item.addView(name);
        if (a.graySleep()) {
            // Whole item grayscale: avatar/icon/badges/name.
            android.graphics.ColorMatrix cm =
                    new android.graphics.ColorMatrix();
            cm.setSaturation(0f);
            android.graphics.Paint paint = new android.graphics.Paint();
            paint.setColorFilter(
                    new android.graphics.ColorMatrixColorFilter(cm));
            item.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
            TextView sleep = new TextView(this);
            sleep.setText("Ngủ đông");
            sleep.setTextSize(8.5f);
            sleep.setTypeface(Ui.fontBold(this));
            sleep.setTextColor(0xFF9AA0A6);
            sleep.setGravity(Gravity.CENTER);
            item.addView(sleep);
        }
        item.setOnClickListener(v -> {
            if (suppressStripClick) return;
            if (a.sleeping() && a.slot != slot()) {
                wakeDialog(a); // never load page while asleep
                return;
            }
            if (a.slot == slot()) return;
            v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(70)
                    .withEndAction(() -> Store.openSlot(this, a.slot)).start();
        });
        item.setOnLongClickListener(v -> {
            // Long-press lifts the icon for drag-reorder; releasing
            // without moving opens the account menu as before.
            dragItem = v;
            dragMoved = false;
            dragLastX = dragStartX;
            v.getParent().requestDisallowInterceptTouchEvent(true);
            v.performHapticFeedback(
                    android.view.HapticFeedbackConstants.LONG_PRESS);
            v.animate().scaleX(1.12f).scaleY(1.12f).alpha(0.92f)
                    .setDuration(120).start();
            v.setElevation(Ui.dp(this, 10));
            v.setBackground(Ui.boundedRipple(this, Ui.accentSoft(this), 14));
            return true;
        });
        item.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                dragStartX = ev.getRawX();
            }
            if (dragItem != v) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - dragStartX;
                    if (Math.abs(dx) > Ui.dp(this, 6)) dragMoved = true;
                    if (dragMoved) {
                        v.setTranslationX(dx - dragOffset(v));
                        maybeSwapDragged(v);
                        autoScrollStrip(ev.getRawX());
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    boolean moved = dragMoved;
                    finishDrag(v);
                    if (!moved
                            && ev.getActionMasked() == MotionEvent.ACTION_UP) {
                        accountMenu(a);
                    }
                    return true;
                }
                default:
                    return true;
            }
        });
        return item;
    }

    /** Translation already absorbed by live reordering of stripBox. */
    private float dragOffset(View v) {
        return v.getTag() instanceof Integer ? dragBaseOffset : 0f;
    }
    private float dragBaseOffset;

    private void maybeSwapDragged(View v) {
        int index = stripBox.indexOfChild(v);
        float center = v.getLeft() + v.getTranslationX() + v.getWidth() / 2f;
        for (int i = 0; i < stripBox.getChildCount(); i++) {
            if (i == index) continue;
            View other = stripBox.getChildAt(i);
            float otherCenter = other.getLeft() + other.getWidth() / 2f;
            boolean cross = (i < index && center < otherCenter)
                    || (i > index && center > otherCenter);
            if (cross) {
                int oldLeft = v.getLeft();
                stripBox.removeView(v);
                stripBox.addView(v, i);
                // Keep the icon under the finger after the gap moves.
                dragBaseOffset += v.getLeft() - oldLeft;
                v.setTranslationX((dragLastX - dragStartX) - dragBaseOffset);
                other.animate().translationX(0f).setDuration(120).start();
                v.performHapticFeedback(
                        android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                break;
            }
        }
        dragLastX = dragStartX + v.getTranslationX() + dragBaseOffset;
    }

    private void autoScrollStrip(float rawX) {
        int[] loc = new int[2];
        stripScroll.getLocationOnScreen(loc);
        int edge = Ui.dp(this, 48);
        if (rawX < loc[0] + edge) stripScroll.smoothScrollBy(-Ui.dp(this, 24), 0);
        else if (rawX > loc[0] + stripScroll.getWidth() - edge) {
            stripScroll.smoothScrollBy(Ui.dp(this, 24), 0);
        }
    }

    private void finishDrag(View v) {
        dragItem = null;
        dragBaseOffset = 0f;
        suppressStripClick = true;
        v.postDelayed(() -> suppressStripClick = false, 350);
        v.animate().scaleX(1f).scaleY(1f).alpha(1f).translationX(0f)
                .setDuration(140).start();
        v.setElevation(0f);
        if (dragMoved) {
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < stripBox.getChildCount(); i++) {
                Object tag = stripBox.getChildAt(i).getTag();
                if (tag instanceof Integer) order.add((Integer) tag);
            }
            Store.reorderAccounts(this, order);
            Toast.makeText(this, "Đã lưu thứ tự tài khoản",
                    Toast.LENGTH_SHORT).show();
        }
        dragMoved = false;
    }

    private void openSeparate(Store.Account a) {
        if (a.slot == slot()) {
            Toast.makeText(this, "Tài khoản này đang là cửa sổ hiện tại."
                    + " Chọn tài khoản khác để mở cạnh bên (chia màn hình),"
                    + " hoặc dùng Cửa sổ nổi.", Toast.LENGTH_LONG).show();
            return;
        }
        Store.openSlotSeparate(this, a.slot);
        if (!isInMultiWindowMode()) {
            Toast.makeText(this, "Đã mở cửa sổ riêng. Nếu chưa chia đôi màn hình:"
                    + " mở Đa nhiệm, giữ thẻ MuseLEHA -> Chia màn hình"
                    + " (tuỳ máy/ROM).", Toast.LENGTH_LONG).show();
        }
    }

    private void separateWindowDialog() {
        java.util.List<Store.Account> others = new ArrayList<>();
        java.util.List<String> labels = new ArrayList<>();
        for (Store.Account a : Store.orderedAccounts(this)) {
            if (!a.used() || a.slot == slot()) continue;
            others.add(a);
            labels.add(a.displayName());
        }
        if (others.isEmpty()) {
            Toast.makeText(this, "Chưa có tài khoản khác để mở cửa sổ riêng",
                    Toast.LENGTH_LONG).show();
            return;
        }
        int[] icons = new int[others.size()];
        java.util.Arrays.fill(icons, R.drawable.ic_window);
        Ui.choiceSheet(this, R.drawable.ic_window,
                "Mở cửa sổ riêng (chia màn hình)",
                labels.toArray(new String[0]), icons, -1, which ->
                        openSeparate(others.get(which)));
    }

    private void enterPip() {
        if (!getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            Toast.makeText(this, "Máy này không hỗ trợ cửa sổ nổi (PiP)",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            PictureInPictureParams.Builder b = new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(3, 4));
            if (Build.VERSION.SDK_INT >= 31) {
                b.setAutoEnterEnabled(
                        Store.settingBool(this, "pipAuto", false));
                b.setSeamlessResizeEnabled(false);
            }
            if (!enterPictureInPictureMode(b.build())) {
                Toast.makeText(this, "Không vào được cửa sổ nổi trên máy này",
                        Toast.LENGTH_LONG).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Không vào được cửa sổ nổi trên máy này",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void updateTaskDescription() {
        try {
            Store.Account a = Store.loadAccount(this, slot());
            setTaskDescription(new ActivityManager.TaskDescription(
                    "MuseLEHA · " + a.displayName()
                            + (Store.loadState(this, slot()).title.isEmpty()
                                    ? "" : " · "
                                    + Store.loadState(this, slot()).title)));
        } catch (Exception ignored) {
        }
    }

    /** Compact chrome in split-screen/narrow windows; bare page in PiP. */
    private void adaptWindow() {
        int widthDp = getResources().getConfiguration().screenWidthDp;
        boolean compact = inPip || isInMultiWindowMode()
                || (widthDp > 0 && widthDp < 600);
        if (barLayout != null) {
            barLayout.setVisibility(inPip ? View.GONE : View.VISIBLE);
        }
        if (compact != compactWindow) {
            compactWindow = compact;
            rebuildStrip();
        }
        updateBrandSub();
    }

    @Override
    public void onMultiWindowModeChanged(boolean isInMultiWindowMode,
                                         Configuration newConfig) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig);
        adaptWindow();
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode,
                                              Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        inPip = isInPictureInPictureMode;
        adaptWindow();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        // configChanges in the manifest: resize/rotate/split never
        // recreates the activity, so the WebView and draft survive.
        super.onConfigurationChanged(newConfig);
        adaptWindow();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Store.settingBool(this, "pipAuto", false)
                && !Store.recentInternalNav(this, 2500) && panelIndex == 0) {
            enterPip();
        }
    }

    /** Show panel over the live page (no reload): jobs/downloads/log/settings. */
    private void showPanel(int index) {
        // back state refreshed at end of showPanel
        panelIndex = index;
        updateBackState();
        if (panelBox == null) return;
        if (index == 0) {
            panelBox.setVisibility(View.GONE);
            return;
        }
        panelBox.removeAllViews();
        panelBox.addView(panelHeader(PANEL_LABELS[index]));
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, Ui.dp(this, 12));
        scroll.addView(content);
        panelBox.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        switch (index) {
            case 1: buildJobsPanel(content); break;
            case 2: buildDownloadsPanel(content); break;
            case 3: buildLogPanel(content); break;
            default: buildSettingsPanel(content); break;
        }
        panelBox.setVisibility(View.VISIBLE);
        panelBox.bringToFront();
        updateBackState();
    }

    private View panelHeader(String title) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 12), Ui.dp(this, 6),
                Ui.dp(this, 4), Ui.dp(this, 0));
        header.addView(Ui.iconTile(this, PANEL_ICONS[panelIndex],
                Ui.accent(this), Ui.accentSoft(this)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.label(this, title, Ui.PAGE_TITLE_SP, Ui.text(this), true);
        t.setSingleLine(true);
        texts.addView(t);
        TextView sub = Ui.label(this,
                Store.loadAccount(this, slot()).displayName(),
                Ui.SECONDARY_SP, Ui.muted(this), false);
        sub.setSingleLine(true);
        texts.addView(sub);
        header.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(Ui.iconButton(this, R.drawable.ic_x, "Đóng",
                Ui.text(this), v -> showPanel(0)));
        return header;
    }

    private void buildJobsPanel(LinearLayout content) {
        List<Jobs.Job> jobs = Jobs.forSlot(this, slot());
        Collections.sort(jobs, (a, b) -> Long.compare(
                a.nextRun == 0 ? Long.MAX_VALUE : a.nextRun,
                b.nextRun == 0 ? Long.MAX_VALUE : b.nextRun));
        if (jobs.isEmpty()) {
            content.addView(Ui.emptyState(this, R.drawable.ic_calendar,
                    "Chưa có lịch gửi việc",
                    "Hẹn giờ để Muse tự gửi việc theo lịch.",
                    "Thêm lịch", R.drawable.ic_plus,
                    v -> openSettings(slot(), "jobs")));
        } else {
            LinearLayout card = Ui.card(this);
            SimpleDateFormat fmt = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());
            for (int i = 0; i < jobs.size(); i++) {
                final Jobs.Job job = jobs.get(i);
                if (i > 0) card.addView(Ui.divider(this));
                String sub = job.repeatLabel() + " " + job.timeLabel()
                        + (job.nextRun > 0 ? " · tới " + fmt.format(new Date(job.nextRun)) : "")
                        + (job.attachments.isEmpty() ? "" : " · " + job.attachments.size() + " tệp");
                String title = job.prompt == null || job.prompt.trim().isEmpty()
                        ? "Việc gửi Muse" : job.prompt.trim();
                card.addView(Ui.row(this, R.drawable.ic_calendar, title, sub,
                        Ui.toggle(this, job.enabled, v -> {
                            job.enabled = v;
                            Jobs.upsert(this, job);
                            if (v) Scheduler.schedule(this, job);
                            else Scheduler.cancel(this, job);
                        }),
                        v -> openSettings(slot(), "jobs")));
            }
            content.addView(card);
        }
        content.addView(Ui.groupTitle(this, R.drawable.ic_settings, "Quản lý"));
        LinearLayout card = Ui.card(this);
        card.addView(Ui.menuRow(this, R.drawable.ic_edit, "Thêm / sửa lịch",
                null, v -> openSettings(slot(), "jobs")));
        content.addView(card);
    }

    private void buildDownloadsPanel(LinearLayout content) {
        List<AutoLog.Entry> downloads = new ArrayList<>();
        for (AutoLog.Entry e : AutoLog.load(this, slot())) {
            if ("download".equals(e.type)) downloads.add(e);
        }
        if (downloads.isEmpty()) {
            content.addView(Ui.emptyState(this, R.drawable.ic_download,
                    "Chưa có tệp nào tải về",
                    "Tệp Muse tạo sẽ tự tải về đúng tên gốc.",
                    null, 0, null));
        } else {
            LinearLayout card = Ui.card(this);
            SimpleDateFormat fmt = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());
            int limit = Math.min(downloads.size(), 50);
            for (int i = 0; i < limit; i++) {
                AutoLog.Entry e = downloads.get(i);
                if (i > 0) card.addView(Ui.divider(this));
                card.addView(Ui.row(this, R.drawable.ic_file, e.text,
                        fmt.format(new Date(e.time)), null, null));
            }
            content.addView(card);
        }
        String folder = Downloader.sanitize(
                Store.loadAccount(this, slot()).displayName(), "Muse " + slot());
        LinearLayout fixCard = Ui.card(this);
        content.addView(Ui.groupTitle(this, R.drawable.ic_folder, "Thư mục tải về"));
        fixCard.addView(Ui.menuRow(this, R.drawable.ic_refresh,
                "Sửa đuôi .bin của tệp đã tải", null, v -> {
                    Toast.makeText(this, "Đang kiểm tra tệp .bin…",
                            Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        int fixed = Downloader.fixBinFiles(this, folder);
                        runOnUiThread(() -> {
                            Toast.makeText(this, fixed > 0
                                    ? "Đã sửa đuôi " + fixed + " tệp"
                                    : "Không có tệp .bin nào sửa được",
                                    Toast.LENGTH_LONG).show();
                            if (panelIndex == 2) showPanel(2);
                        });
                    }).start();
                }));
        content.addView(fixCard);
        TextView where = Ui.label(this,
                "Tệp nằm trong Downloads/MuseLEHA/" + folder + "/",
                12.5f, Ui.muted(this), false);
        where.setPadding(Ui.dp(this, 12), Ui.dp(this, 8),
                Ui.dp(this, 12), 0);
        content.addView(where);
    }

    private void buildLogPanel(LinearLayout content) {
        List<AutoLog.Entry> entries = AutoLog.load(this, slot());
        if (entries.isEmpty()) {
            content.addView(Ui.emptyState(this, R.drawable.ic_list,
                    "Chưa có nhật ký",
                    "Hoạt động tự động sẽ hiện ở đây.", null, 0, null));
            return;
        }
        LinearLayout card = Ui.card(this);
        SimpleDateFormat fmt = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());
        int limit = Math.min(entries.size(), 100);
        for (int i = 0; i < limit; i++) {
            AutoLog.Entry e = entries.get(i);
            if (i > 0) card.addView(Ui.divider(this));
            card.addView(Ui.row(this,
                    "payment".equals(e.type) ? R.drawable.ic_alert
                            : R.drawable.ic_check_circle,
                    e.text, fmt.format(new Date(e.time)), null, null));
        }
        content.addView(card);
    }

    private void buildSettingsPanel(LinearLayout content) {
        final Store.Account account = Store.loadAccount(this, slot());
        content.addView(Ui.groupTitle(this, R.drawable.ic_user, "Hồ sơ"));
        LinearLayout profile = Ui.card(this);
        profile.addView(Ui.menuRow(this, R.drawable.ic_edit, "Đổi tên",
                account.displayName(), v -> renameDialog(account)));
        profile.addView(Ui.divider(this));
        profile.addView(Ui.row(this, R.drawable.ic_camera, "Ảnh đại diện", null,
                Ui.valueChevron(this, Store.hasAvatar(this, slot()) ? "Đã đặt" : ""),
                v -> openSettings(slot(), null)));
        profile.addView(Ui.divider(this));
        profile.addView(Ui.menuRow(this, R.drawable.ic_note, "Ghi chú",
                account.hasNote() ? account.note.trim().split("\n")[0] : null,
                v -> noteDialog(account)));
        profile.addView(Ui.divider(this));
        profile.addView(Ui.row(this, R.drawable.ic_star, "Ưu tiên lên đầu", null,
                Ui.toggle(this, account.pinned, v -> {
                    account.pinned = v;
                    Store.saveAccount(this, account);
                    rebuildStrip();
                }), null));
        content.addView(profile);

        content.addView(Ui.groupTitle(this, Ui.night(this)
                ? R.drawable.ic_sun : R.drawable.ic_moon, "Hiển thị"));
        LinearLayout display = Ui.card(this);
        display.addView(Ui.row(this, Ui.night(this) ? R.drawable.ic_moon
                        : R.drawable.ic_sun,
                "Giao diện tối", Ui.night(this) ? "Đang bật" : "Đang tắt",
                Ui.toggle(this, Ui.night(this), v -> toggleThemeInPlace()),
                null));
        content.addView(display);

        content.addView(Ui.groupTitle(this, R.drawable.ic_power,
                "Ngủ đông tài khoản"));
        LinearLayout offCard = Ui.card(this);
        String[] sleepNames = {"Đang thức", "Ngủ đông hiện xám",
                "Ngủ đông ẩn"};
        String[] sleepSubs = {
                "Hoạt động bình thường",
                "Hiện xám trên thanh tài khoản, tắt chạy nền, "
                        + "vẫn đăng nhập",
                "Ẩn khỏi thanh tài khoản, tắt chạy nền, "
                        + "vẫn đăng nhập; đánh thức trong Quản lý"};
        for (int mode = 0; mode < 3; mode++) {
            final int m = mode;
            if (mode > 0) offCard.addView(Ui.divider(this));
            offCard.addView(Ui.row(this, R.drawable.ic_power,
                    sleepNames[mode], sleepSubs[mode],
                    Ui.valueChevron(this,
                            account.sleepMode == mode ? "Đang chọn" : null),
                    v -> {
                        applySleepMode(account, m);
                        Toast.makeText(this, m == 0
                                ? "Đã đánh thức tài khoản"
                                : "Đã cho tài khoản ngủ đông — "
                                        + "vẫn đăng nhập",
                                Toast.LENGTH_SHORT).show();
                        showPanel(4);
                    }));
        }
        content.addView(offCard);

        content.addView(Ui.groupTitle(this, R.drawable.ic_zap, "Tự động"));
        LinearLayout auto = Ui.card(this);
        auto.addView(Ui.row(this, R.drawable.ic_download, "Tự tải file", null,
                Ui.toggle(this, account.autoDownload, v -> {
                    account.autoDownload = v;
                    Store.saveAccount(this, account);
                }), null));
        auto.addView(Ui.divider(this));
        auto.addView(approveToggleRow(account, () -> showPanel(4)));
        auto.addView(Ui.divider(this));
        auto.addView(Ui.row(this, R.drawable.ic_power, "Chạy nền", null,
                Ui.toggle(this, account.keepAlive, v -> {
                    account.keepAlive = v;
                    Store.saveAccount(this, account);
                    if (v) Scheduler.startKeepAlive(this, slot());
                    else Scheduler.stopKeepAlive(this, slot());
                }), null));
        content.addView(auto);

        content.addView(Ui.groupTitle(this, R.drawable.ic_settings, "Quản lý"));
        LinearLayout other = Ui.card(this);
        other.addView(Ui.menuRow(this, R.drawable.ic_user,
                "Cài đặt tài khoản", null, v -> openSettings(slot(), null)));
        other.addView(Ui.divider(this));
        other.addView(Ui.menuRow(this, R.drawable.ic_shield,
                "Danh tính & sandbox",
                Store.profileOf(this, account).name + " · "
                        + Profiles.sourceLabel(account.sandboxOverride)
                        + " · " + Sandbox.uaLabel(
                                Store.effectiveSandbox(this, account)
                                        .uaPreset),
                v -> openSettings(slot(), null)));
        other.addView(Ui.divider(this));
        other.addView(Ui.menuRow(this, R.drawable.ic_save, "Sao lưu",
                null, v -> openMain("backup", slot())));
        other.addView(Ui.divider(this));
        other.addView(Ui.menuRow(this, R.drawable.ic_restore, "Khôi phục",
                null, v -> openMain("restore", slot())));
        other.addView(Ui.divider(this));
        other.addView(Ui.menuRow(this, R.drawable.ic_settings,
                "Cài đặt chung", null, v -> openMain("settings", slot())));
        content.addView(other);
    }

    /**
     * Tự duyệt ngầm: a visible per-account function, OFF by default.
     * Turning it on sets mode "trừ thanh toán/mua hàng" + silent hide;
     * payment/purchase prompts always stay visible. Status pill in sub.
     */
    private View approveToggleRow(final Store.Account account, Runnable refresh) {
        boolean on = account.approveMode != 0 && account.silentApprove;
        String sub = on ? "Đang bật · trừ thanh toán/mua hàng"
                : "Đang tắt · bật để tự duyệt ngầm";
        return Ui.row(this, R.drawable.ic_eye, "Tự duyệt ngầm", sub,
                Ui.toggle(this, on, v -> {
                    account.approveMode = v ? 1 : 0;
                    account.silentApprove = v;
                    Store.saveAccount(this, account);
                    if (webView != null && bridge != null) {
                        AutoEngine.attachAndInject(webView, bridge, slot());
                    }
                    Toast.makeText(this, v
                            ? "Đã bật tự duyệt ngầm (trừ thanh toán/mua hàng)"
                            : "Đã tắt tự duyệt ngầm", Toast.LENGTH_SHORT).show();
                    if (refresh != null) refresh.run();
                }), null);
    }



    private void healthDialog() {
        LinearLayout box = Ui.card(this);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        box.setLayoutParams(boxLp);
        box.setElevation(0);
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat(
                "dd/MM HH:mm", java.util.Locale.getDefault());
        boolean firstHealth = true;
        for (Store.Account a : Store.loadAccounts(this)) {
            if (!a.used()) continue;
            if (!firstHealth) box.addView(Ui.divider(this));
            firstHealth = false;
            Store.State st = Store.loadState(this, a.slot);
            String sub = (a.sleeping() ? a.sleepLabel() + " · " : "")
                    + (TokenUsage.hasAdditional(
                            st.tokenAdditionalPercent,
                            st.tokenAdditionalUnlimited)
                            ? "Token bổ sung " + TokenUsage.additionalLabel(
                                    st.tokenAdditionalPercent,
                                    st.tokenAdditionalUnlimited) + " · "
                            : "")
                    + (st.tokenPercent >= 0
                            ? "Hạn mức tuần "
                                    + TokenUsage.label(st.tokenPercent)
                            : "Token chưa đọc")
                    + " · " + (Store.hasLoginData(this, a.slot)
                    ? "Có đăng nhập" : "Chưa thấy đăng nhập")
                    + (a.keepAlive ? " · chạy nền" : "")
                    + (a.autoDownload ? " · tự tải" : "")
                    + (st.lastOpened > 0
                    ? " · mở cuối " + fmt.format(new java.util.Date(st.lastOpened))
                    : "");
            box.addView(Ui.menuRow(this, R.drawable.ic_user,
                    a.displayName(), sub, null));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        Ui.sheet(this, R.drawable.ic_check_circle,
                "Trạng thái các Muse", null, scroll,
                java.util.Collections.singletonList(
                        new Ui.Action(R.drawable.ic_x, "Đóng",
                                false, false, null)));
    }

    private void shareToOther() {
        String url = webView == null ? "" : webView.getUrl();
        String title = webView == null ? "" : webView.getTitle();
        Store.putSetting(this, "sharedClip",
                (title == null ? "" : title) + "\n" + (url == null ? "" : url));
        Store.putSetting(this, "sharedFrom",
                Store.loadAccount(this, slot()).displayName());
        Toast.makeText(this, "Đã gửi trang này — Muse khác mở Menu → Nhận trang từ Muse khác",
                Toast.LENGTH_LONG).show();
    }

    private void receiveShared() {
        String clip = Store.settingString(this, "sharedClip", "");
        if (clip.isEmpty()) {
            Toast.makeText(this, "Chưa có trang nào được gửi từ Muse khác",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String from = Store.settingString(this, "sharedFrom", "");
        Ui.sheet(this, R.drawable.ic_restore, "Trang từ Muse khác: " + from, clip,
                null, java.util.Arrays.asList(Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_copy, "Sao chép", () -> {
                            ClipboardManager cm = (ClipboardManager)
                                    getSystemService(CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(
                                    ClipData.newPlainText("MuseLEHA", clip));
                        })));
    }

    /** Đội Muse coordination screen (auto-order + cross-check). */
    private void openTeam() {
        Store.touchInternalNav(this);
        Intent i = new Intent();
        i.setClassName(getPackageName(), "com.leha.museleha.TeamActivity");
        i.putExtra("slot", slot());
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Chưa mở được Đội Muse phối hợp",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void accountMenu(final Store.Account a) {
        boolean self = a.slot == slot();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final android.app.AlertDialog[] holder =
                new android.app.AlertDialog[1];
        java.util.function.Consumer<Runnable> go = action -> {
            if (holder[0] != null) holder[0].dismiss();
            action.run();
        };
        box.addView(Ui.menuRow(this,
                self ? R.drawable.ic_pip : R.drawable.ic_window,
                self ? "Cửa sổ nổi (PiP)" : "Mở cửa sổ riêng", null,
                v -> go.accept(() -> {
                    if (self) enterPip(); else openSeparate(a);
                })));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_edit, "Đổi tên", null,
                v -> go.accept(() -> renameDialog(a))));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_arrow_left,
                "Chuyển sang trái", "Sắp xếp vị trí trên thanh tài khoản",
                v -> go.accept(() -> {
                    if (Store.moveAccount(this, a.slot, -1)) rebuildStrip();
                })));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_arrow_right,
                "Chuyển sang phải", "Sắp xếp vị trí trên thanh tài khoản",
                v -> go.accept(() -> {
                    if (Store.moveAccount(this, a.slot, 1)) rebuildStrip();
                })));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_note, "Ghi chú", null,
                v -> go.accept(() -> noteDialog(a))));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_camera,
                "Ảnh đại diện", null,
                v -> go.accept(() -> openSettings(a.slot, null))));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_star,
                a.pinned ? "Bỏ ưu tiên" : "Ưu tiên lên đầu", null,
                v -> go.accept(() -> {
                    a.pinned = !a.pinned;
                    Store.saveAccount(this, a);
                    rebuildStrip();
                })));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_palette, "Đổi màu",
                null, v -> go.accept(() -> colorDialog(a))));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_users,
                "Hồ sơ: " + Store.profileOf(this, a).name,
                "Sandbox " + Profiles.sourceLabel(a.sandboxOverride)
                        + " · chạm để quản lý hồ sơ",
                v -> go.accept(this::manageProfilesDialog)));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_settings,
                "Cài đặt tài khoản", null,
                v -> go.accept(() -> openSettings(a.slot, null))));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_calendar,
                "Lịch gửi việc", null,
                v -> go.accept(() -> openSettings(a.slot, "jobs"))));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_power,
                "Đóng tài khoản", null, v -> go.accept(() -> {
                    if (self) closeSelf(false);
                    else {
                        Store.sendCloseSlot(this, a.slot);
                        Store.removeFromOpenOrder(this, a.slot);
                    }
                })));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_power,
                a.sleeping() ? "Đánh thức tài khoản"
                        : "Ngủ đông hiện xám",
                a.sleeping() ? a.sleepLabel()
                        : "Hiện xám, tắt chạy nền, vẫn đăng nhập",
                v -> go.accept(() -> applySleepMode(a,
                        a.sleeping() ? 0 : 1))));
        if (!a.sleeping()) {
            box.addView(Ui.divider(this));
            box.addView(Ui.menuRow(this, R.drawable.ic_power,
                    "Ngủ đông ẩn",
                    "Ẩn khỏi thanh, tắt chạy nền, vẫn đăng nhập",
                    v -> go.accept(() -> applySleepMode(a, 2))));
        }
        box.addView(Ui.divider(this));
        // Delete account (1.7.4): red icon+label, always in long-press.
        box.addView(Ui.row(this, R.drawable.ic_trash, "Xoá tài khoản",
                "Xoá hẳn " + a.displayName() + " khỏi app",
                Ui.valueChevron(this, null),
                v -> go.accept(() -> confirmDeleteAccount(a)), true));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        holder[0] = Ui.sheet(this, R.drawable.ic_user, a.displayName(),
                self ? "Tài khoản đang dùng" : null, scroll,
                java.util.Collections.singletonList(
                        new Ui.Action(R.drawable.ic_x, "Đóng",
                                false, false, null)));
    }

    /** 1.9.14 Quản lý hồ sơ: create/rename/delete profiles,
     *  move accounts. Deleting moves accounts to Mặc định. */
    private void manageProfilesDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final android.app.AlertDialog[] holder =
                new android.app.AlertDialog[1];
        java.util.List<Profiles.Profile> profiles =
                Store.loadProfiles(this);
        java.util.List<Store.Account> accounts =
                Store.orderedAccounts(this);
        for (final Profiles.Profile pr : profiles) {
            int count = 0;
            for (Store.Account a : accounts) {
                if (a.used() && pr.id.equals(a.profileId)) count++;
            }
            LinearLayout trail = new LinearLayout(this);
            trail.setOrientation(LinearLayout.HORIZONTAL);
            trail.setGravity(Gravity.CENTER_VERTICAL);
            trail.addView(Ui.iconButton(this, R.drawable.ic_edit,
                    "Đổi tên hồ sơ", Ui.text(this), v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        renameProfileDialog(pr);
                    }));
            if (!Profiles.DEFAULT_ID.equals(pr.id)) {
                trail.addView(Ui.iconButton(this, R.drawable.ic_trash,
                        "Xoá hồ sơ", Ui.danger(this), v -> {
                            if (holder[0] != null) holder[0].dismiss();
                            Ui.confirm(this, R.drawable.ic_trash,
                                    "Xoá hồ sơ " + pr.name + "?",
                                    "Tài khoản trong hồ sơ chuyển về "
                                            + "Mặc định, không tài khoản "
                                            + "nào bị xoá.",
                                    R.drawable.ic_trash, "Xoá hồ sơ",
                                    true, () -> {
                                        Profiles.Result r =
                                                Store.deleteProfile(
                                                        this, pr.id);
                                        Toast.makeText(this, r.ok
                                                ? "Đã xoá hồ sơ, chuyển "
                                                        + r.moved
                                                        + " tài khoản về "
                                                        + "Mặc định"
                                                : r.error,
                                                Toast.LENGTH_LONG).show();
                                        rebuildStrip();
                                        manageProfilesDialog();
                                    });
                        }));
            }
            box.addView(Ui.row(this, R.drawable.ic_users, pr.name,
                    count + " tài khoản · sandbox chung cho tài khoản "
                            + "Theo hồ sơ",
                    trail, null));
            box.addView(Ui.divider(this));
        }
        box.addView(Ui.menuRow(this, R.drawable.ic_plus,
                "Tạo hồ sơ", null, v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    createProfileDialog();
                }));
        box.addView(Ui.divider(this));
        for (final Store.Account a : accounts) {
            if (!a.used() && a.slot != slot()) continue;
            box.addView(Ui.menuRow(this, R.drawable.ic_user,
                    a.displayName(),
                    "Hồ sơ " + Store.profileOf(this, a).name
                            + " · chạm để chuyển hồ sơ",
                    v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        moveAccountProfileDialog(a);
                    }));
            box.addView(Ui.divider(this));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        holder[0] = Ui.sheet(this, R.drawable.ic_users,
                "Quản lý hồ sơ",
                "Hồ sơ → tài khoản → thẻ", scroll,
                java.util.Collections.singletonList(
                        new Ui.Action(R.drawable.ic_x, "Đóng",
                                false, false, null)));
    }

    private void createProfileDialog() {
        EditText input = new EditText(this);
        input.setHint("Tên hồ sơ, ví dụ: Khách A");
        input.setSingleLine(true);
        Ui.styleInput(this, input);
        Ui.sheet(this, R.drawable.ic_users, "Tạo hồ sơ", null,
                dialogBox(input), java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_check, "Tạo", () -> {
                            Profiles.Result r = Profiles.create(
                                    Store.loadProfiles(this),
                                    input.getText().toString(),
                                    "p" + System.currentTimeMillis());
                            if (!r.ok) {
                                Toast.makeText(this, r.error,
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                            Store.saveProfiles(this, r.profiles);
                            rebuildStrip();
                            manageProfilesDialog();
                        })));
    }

    private void renameProfileDialog(final Profiles.Profile pr) {
        EditText input = new EditText(this);
        input.setText(pr.name);
        input.setSingleLine(true);
        Ui.styleInput(this, input);
        Ui.sheet(this, R.drawable.ic_edit, "Đổi tên hồ sơ", null,
                dialogBox(input), java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_check, "Lưu", () -> {
                            Profiles.Result r = Profiles.rename(
                                    Store.loadProfiles(this), pr.id,
                                    input.getText().toString());
                            if (!r.ok) {
                                Toast.makeText(this, r.error,
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                            Store.saveProfiles(this, r.profiles);
                            rebuildStrip();
                            manageProfilesDialog();
                        })));
    }

    private void moveAccountProfileDialog(final Store.Account a) {
        java.util.List<Profiles.Profile> profiles =
                Store.loadProfiles(this);
        String[] names = new String[profiles.size()];
        int[] icons = new int[profiles.size()];
        int current = 0;
        for (int i = 0; i < profiles.size(); i++) {
            names[i] = profiles.get(i).name;
            icons[i] = R.drawable.ic_users;
            if (profiles.get(i).id.equals(a.profileId)) current = i;
        }
        Ui.choiceSheet(this, R.drawable.ic_users,
                a.displayName() + " → hồ sơ", names, icons, current,
                which -> {
                    a.profileId = profiles.get(which).id;
                    Store.saveAccount(this, a);
                    rebuildStrip();
                    Toast.makeText(this, "Đã chuyển "
                            + a.displayName() + " sang hồ sơ "
                            + profiles.get(which).name,
                            Toast.LENGTH_SHORT).show();
                    manageProfilesDialog();
                });
    }

    /** Menu Quản lý > Quản lý tài khoản: every account + delete icon. */
    private void manageAccountsDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final android.app.AlertDialog[] holder =
                new android.app.AlertDialog[1];
        boolean any = false;
        for (final Store.Account a : Store.orderedAccounts(this)) {
            if (!a.used() && a.slot != slot()) continue;
            any = true;
            LinearLayout trail = new LinearLayout(this);
            trail.setOrientation(LinearLayout.HORIZONTAL);
            trail.setGravity(Gravity.CENTER_VERTICAL);
            if (a.slot == slot()) {
                trail.addView(Ui.statusPill(this, "Đang dùng", true));
            }
            if (a.sleeping()) {
                trail.addView(Ui.statusPill(this,
                        a.graySleep() ? "Ngủ đông xám" : "Ngủ đông ẩn",
                        false));
            }
            trail.addView(Ui.iconButton(this, R.drawable.ic_trash,
                    "Xoá", Ui.danger(this), v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        confirmDeleteAccount(a);
                    }));
            LinearLayout row = Ui.row(this, R.drawable.ic_user,
                    a.displayName(),
                    "Hồ sơ " + Store.profileOf(this, a).name
                            + " · Sandbox "
                            + Profiles.sourceLabel(a.sandboxOverride)
                            + (a.sleeping()
                                    ? " · " + a.sleepLabel()
                                    : ""),
                    trail, v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        if (a.sleeping()) applySleepMode(a, 0);
                        if (a.slot != slot()) Store.openSlot(this, a.slot);
                    });
            box.addView(row);
            box.addView(Ui.divider(this));
        }
        if (!any) {
            box.addView(Ui.emptyState(this, R.drawable.ic_user,
                    "Chưa có tài khoản nào", "Bấm Thêm tài khoản bên dưới.",
                    null, 0, null));
        }
        box.addView(Ui.menuRow(this, R.drawable.ic_users,
                "Quản lý hồ sơ",
                "Tạo/đổi tên/xoá hồ sơ, chuyển tài khoản", v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    manageProfilesDialog();
                }));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_user_plus,
                "Thêm tài khoản",
                "Tối đa " + Store.SLOTS + " tài khoản", v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    addAccountDialog();
                }));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        holder[0] = Ui.sheet(this, R.drawable.ic_users,
                "Quản lý tài khoản",
                "Nhấn biểu tượng thùng rác để xoá tài khoản", scroll,
                java.util.Collections.singletonList(
                        new Ui.Action(R.drawable.ic_x, "Đóng",
                                false, false, null)));
    }

    private void confirmDeleteAccount(final Store.Account a) {
        Ui.confirm(this, R.drawable.ic_trash,
                "Xoá tài khoản " + a.displayName() + "?",
                "Đăng nhập, hồ sơ, lịch gửi việc và cài đặt của "
                        + a.displayName() + " sẽ bị xoá khỏi app, "
                        + "không khôi phục lại được. Nên sao lưu trước "
                        + "nếu còn cần. Ô trống sẽ được Thêm tài khoản dùng lại.",
                R.drawable.ic_trash, "Xoá tài khoản", true,
                () -> openMain("deleteAccount", a.slot));
    }

    private void noteDialog(final Store.Account a) {
        EditText input = new EditText(this);
        input.setHint("Ghi chú cho tài khoản này");
        input.setText(a.note == null ? "" : a.note);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(3);
        input.setGravity(Gravity.TOP);
        Ui.styleInput(this, input);
        Ui.sheet(this, R.drawable.ic_note, "Ghi chú · " + a.displayName(),
                null, dialogBox(input), java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_check, "Lưu ghi chú", () -> {
                            a.note = input.getText().toString();
                            Store.saveAccount(this, a);
                            rebuildStrip();
                            if (panelIndex == 4) showPanel(4);
                        })));
    }

    /** Search accounts by name/note (diacritic-insensitive), tap to switch. */
    private void searchDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText query = new EditText(this);
        query.setHint("Tìm theo tên hoặc ghi chú");
        query.setSingleLine(true);
        Ui.styleInput(this, query);
        box.addView(query);
        ScrollView scroll = new ScrollView(this);
        final LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        box.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 360)));
        final android.app.AlertDialog[] holder = new android.app.AlertDialog[1];
        Runnable refill = () -> {
            results.removeAllViews();
            String q = Store.fold(query.getText().toString().trim());
            for (final Store.Account a : Store.orderedAccounts(this)) {
                if (!a.used()) continue;
                if (!q.isEmpty() && !Store.fold(a.displayName()).contains(q)
                        && !Store.fold(a.note).contains(q)) continue;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(this, 6), Ui.dp(this, 8),
                        Ui.dp(this, 6), Ui.dp(this, 8));
                row.setClickable(true);
                row.setClipToOutline(true);
                row.setElevation(Ui.dp(this, 2));
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                slp.setMargins(0, 0, 0, Ui.dp(this, 8));
                row.setLayoutParams(slp);
                row.setBackground(Ui.boundedRipple(this, Ui.surface(this), 20));
                row.setContentDescription(a.displayName());
                View avatar = Ui.avatarView(this, a, 40, 16);
                LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(
                        Ui.dp(this, 32), Ui.dp(this, 32));
                avLp.setMargins(0, 0, Ui.dp(this, 12), 0);
                avatar.setLayoutParams(avLp);
                row.addView(avatar);
                LinearLayout texts = new LinearLayout(this);
                texts.setOrientation(LinearLayout.VERTICAL);
                TextView name = Ui.label(this, a.displayName(), Ui.ROW_TEXT_SP,
                        Ui.text(this), a.slot == slot());
                name.setSingleLine(false);
                name.setMaxLines(2);
                name.setEllipsize(null);
                texts.addView(name);
                if (a.hasNote()) {
                    TextView note = Ui.label(this,
                            a.note.trim().split("\n")[0], 12, Ui.muted(this), false);
                    note.setSingleLine(false);
                    note.setMaxLines(2);
                    note.setEllipsize(null);
                    texts.addView(note);
                }
                row.addView(texts, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (a.pinned) {
                    row.addView(Ui.icon(this, R.drawable.ic_star,
                            Ui.accent(this), 16));
                }
                row.addView(Ui.icon(this, R.drawable.ic_chevron_right,
                        Ui.muted(this), 18));
                row.setOnClickListener(v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    if (a.slot != slot()) Store.openSlot(this, a.slot);
                });
                results.addView(row);
            }
            if (results.getChildCount() == 0) {
                results.addView(Ui.emptyState(this, R.drawable.ic_search,
                        "Không thấy tài khoản nào",
                        "Thử từ khoá khác.", null, 0, null));
            }
        };
        query.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {
                refill.run();
            }
            @Override public void afterTextChanged(android.text.Editable e) {}
        });
        refill.run();
        holder[0] = Ui.sheet(this, R.drawable.ic_search, "Tìm tài khoản",
                null, box, java.util.Collections.singletonList(
                        new Ui.Action(R.drawable.ic_x, "Đóng",
                                false, false, null)));
    }

    private void openSettings(int targetSlot, String section) {
        Store.touchInternalNav(this);
        Intent i = new Intent(this, AccountSettingsActivity.class);
        i.putExtra(AccountSettingsActivity.EXTRA_SLOT, targetSlot);
        if (section != null) i.putExtra(AccountSettingsActivity.EXTRA_SECTION, section);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    private EditText dialogInput(String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value == null ? "" : value);
        et.setSingleLine(true);
        et.setSelection(et.getText().length());
        Ui.styleInput(this, et);
        return et;
    }

    private LinearLayout dialogBox(View view) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(view);
        return box;
    }

    /** Add one account (1 account = 1 Muse), allocating a free slot. */
    private void addAccountDialog() {
        final long tapAt = System.currentTimeMillis();
        Perf.log(getFilesDir(), "add-account tap acc" + slot(), 0);
        Store.Account empty = null;
        int used = 0;
        for (Store.Account a : Store.loadAccounts(this)) {
            if (a.used()) used++;
            else if (empty == null) empty = a;
        }
        if (empty == null) {
            Toast.makeText(this, "Đã đủ " + Store.SLOTS
                    + " tài khoản (giới hạn máy)", Toast.LENGTH_LONG).show();
            return;
        }
        final Store.Account target = empty;
        target.app = "muse"; // Muse-only: no app picker
        addAccountNameDialog(target, used, tapAt);
    }

    private void addAccountNameDialog(final Store.Account target, int used,
                                      final long tapAt) {
        String suggested = Store.appName(target.app) + " " + (used + 1);
        final EditText input = dialogInput("Tên tài khoản", suggested);
        // 1.9.14: choose the Hồ sơ for the new account.
        java.util.List<Profiles.Profile> profiles =
                Store.loadProfiles(this);
        final String[] chosenProfile = {Profiles.DEFAULT_ID};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(input);
        final TextView profileLabel = Ui.label(this,
                "Hồ sơ: Mặc định (chạm để đổi)", 13,
                Ui.text(this), false);
        profileLabel.setPadding(Ui.dp(this, 4), Ui.dp(this, 10),
                Ui.dp(this, 4), Ui.dp(this, 4));
        profileLabel.setClickable(true);
        profileLabel.setOnClickListener(v -> {
            String[] names = new String[profiles.size()];
            int[] icons = new int[profiles.size()];
            for (int i = 0; i < profiles.size(); i++) {
                names[i] = profiles.get(i).name;
                icons[i] = R.drawable.ic_users;
            }
            Ui.choiceSheet(this, R.drawable.ic_users,
                    "Hồ sơ cho tài khoản mới", names, icons, 0,
                    which -> {
                        chosenProfile[0] = profiles.get(which).id;
                        profileLabel.setText("Hồ sơ: "
                                + profiles.get(which).name
                                + " (chạm để đổi)");
                    });
        });
        box.addView(profileLabel);
        Ui.sheet(this, R.drawable.ic_user_plus, "Thêm tài khoản", null,
                box, java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_plus, "Thêm tài khoản", () -> {
                            String name = input.getText().toString().trim();
                            target.name = name.isEmpty() ? suggested : name;
                            target.createdAt = System.currentTimeMillis();
                            // New account: auto-approve OFF until user turns
                            // it on in menu Tự động (not auto-default).
                            target.approveMode = 0;
                            target.silentApprove = false;
                            target.profileId = chosenProfile[0];
                            target.sandboxOverride = false;
                            Store.saveAccount(this, target);
                            Perf.log(getFilesDir(),
                                    "add-account save+open slot"
                                            + target.slot,
                                    System.currentTimeMillis() - tapAt);
                            Store.openSlot(this, target.slot);
                        })));
    }

    private void renameDialog(final Store.Account a) {
        final EditText input = dialogInput("Tên tài khoản", a.name);
        Ui.sheet(this, R.drawable.ic_edit, "Đổi tên tài khoản", null,
                dialogBox(input), java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_check, "Lưu tên", () -> {
                            String name = input.getText().toString().trim();
                            if (!name.isEmpty()) {
                                a.name = name;
                                Store.saveAccount(this, a);
                                rebuildStrip();
                                updateBrandSub();
                            }
                        })));
    }

    private void colorDialog(final Store.Account a) {
        int[] icons = new int[Store.PALETTE_NAMES.length];
        java.util.Arrays.fill(icons, R.drawable.ic_palette);
        Ui.choiceSheet(this, R.drawable.ic_palette, "Đổi màu tài khoản",
                Store.PALETTE_NAMES, icons, -1, which -> {
                    a.color = Store.PALETTE[which];
                    Store.saveAccount(this, a);
                    rebuildStrip();
                });
    }

    /** Backup/restore/settings/delete run in the main process. */
    private void openMain(String action, int targetSlot) {
        Store.touchInternalNav(this);
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra(MainActivity.EXTRA_ACTION, action);
        i.putExtra(MainActivity.EXTRA_SLOT, targetSlot);
        i.putExtra(MainActivity.EXTRA_RETURN_SLOT, slot());
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    /**
     * Inject page scripts as early as possible, not only onPageFinished:
     * a Drive link tapped (or an approval dialog shown) while the SPA is
     * still loading previously had no intercept/observer at all. Scripts
     * are idempotent in-page; native throttling avoids re-parsing the
     * bundle on every progress tick / SPA history update.
     */
    private void injectPageScripts(WebView view, boolean force) {
        if (view == null || bridge == null) return;
        String url = view.getUrl();
        if (url == null || !(url.startsWith("http://")
                || url.startsWith("https://"))) return;
        Store.Account account = Store.loadAccount(this, slot());
        String config = account.autoDownload + "|" + account.approveMode
                + "|" + account.silentApprove + "|" + account.dlOnlyNew;
        long now = System.currentTimeMillis();
        if (!force && url.equals(lastInjectUrl)
                && config.equals(lastInjectConfig)) {
            return;
        }
        lastInjectUrl = url;
        lastInjectConfig = config;
        lastInjectAt = now;
        AutoEngine.attachAndInject(view, bridge, slot());
    }

    /** Settings changed in another activity (auto-approve/download
     *  toggles): push the new config into the live page on return, so
     *  enabling silent approve takes effect without a reload. */
    private void refreshPageScriptsIfConfigChanged() {
        if (webView == null || bridge == null) return;
        Store.Account account = Store.loadAccount(this, slot());
        String config = account.autoDownload + "|" + account.approveMode
                + "|" + account.silentApprove + "|" + account.dlOnlyNew;
        if (!config.equals(lastInjectConfig)) {
            injectPageScripts(webView, true);
        }
    }

    private void setupWebView(final WebView view) {
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setOffscreenPreRaster(true);
        s.setSaveFormData(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        // Image loading is per-account sandbox (applySandboxToView).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true);
        }
        view.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(true);
        s.setGeolocationEnabled(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            s.setSafeBrowsingEnabled(true);
        }
        // Strip the WebView markers so Google/Meta login does not block us
        // as an "embedded webview". This stripped UA is the account's
        // Mặc định identity; sandbox presets replace it per account.
        if (originalUa == null) {
            String ua = s.getUserAgentString();
            originalUa = ua == null ? null
                    : ua.replace("; wv", "").replace("Version/4.0 ", "");
        }

        // One bridge per account activity, shared by the main view and
        // any popup: recreating it for a popup overwrote the field and
        // the page URL/referer the main page downloads relied on.
        if (bridge == null) {
            bridge = new AutoEngine.Bridge(this, slot());
            bridge.setDownloadUi(null); // 1.9.7 silent downloads: shade only
            bridge.setEditorShotUi(this::editorScreenshot);
            bridge.setApproveUi(new AutoEngine.Bridge.ApproveUi() {
                @Override public void onAutoApproved(String snippet) {
                    long now = System.currentTimeMillis();
                    if (now - lastApproveChipAt < 8000) return;
                    lastApproveChipAt = now;
                    long nowMs = System.currentTimeMillis();
                    if (nowMs - lastApproveChipAt >= 8000) {
                        lastApproveChipAt = nowMs;
                        showStatusChip("Đã tự duyệt", 1800);
                    }
                }
                @Override public void onNeedsUser(String snippet) {
                    showStatusChip("Cần bạn tự duyệt · thanh toán/"
                            + "không hoàn tác", 6000);
                }
            });
            bridge.setTokenUi(pct -> {
                if (System.currentTimeMillis() > tokenArmedUntil) return;
                tokenInFlight = false;
                tokenFailures = 0;
                saveTokenPct(pct);
            });
            bridge.setTokenMetersUi(json -> {
                if (System.currentTimeMillis() > tokenArmedUntil) return;
                tokenInFlight = false;
                tokenFailures = 0;
                saveTokenMetersJson(json);
            });
            bridge.setBlobRetryHandler((url, name) ->
                    streamBlobInPage(popupView != null ? popupView : webView,
                            url, name));
        }
        // Apply this slot's sandbox (UA/desktop/images/cookies/proxy)
        // to this view only; other accounts live in other processes.
        Sandbox.Config cfg = Store.effectiveSandbox(this,
                Store.loadAccount(this, slot()));
        sandboxCfg = cfg;
        sandboxKeyApplied = cfg.key();
        applySandboxToView(view, cfg);
        applySandboxProxy(cfg);
        registerDocumentStart(view, cfg);
        bridge.setTitleUi(name -> {
            if (name != null && !name.isEmpty() && stripBox != null) {
                // Debounce: title can flap during SPA navigation;
                // full strip rebuild each time janked scrolling.
                stripBox.removeCallbacks(stripRebuild);
                stripBox.postDelayed(stripRebuild, 700);
            }
        });
        view.addJavascriptInterface(bridge, "MuseLEHA");

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        // Third-party cookie policy is per-account sandbox, applied
        // in applySandboxToView above.

        view.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url,
                                      android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (url != null) lastPageUrl = url;
                if (view == webView || view == popupView) { setReloading(true); updateBackState(); }
                scrubPageIdentity(view);
                injectSandboxScripts(view, false, url);
                // A _blank Drive/file link opens this popup with a
                // transport load that never passes shouldOverrideUrlLoading,
                // so the Drive preview used to sit there and its own
                // download button failed. Intercept here instead:
                // background download, popup closed, chip only.
                if (view == popupView && url != null
                        && (DriveLinks.isDriveFileUrl(url)
                            || FileNames.isDownloadUrl(url))) {
                    view.stopLoading();
                    startManualDownload(webView, url, null, null, null);
                    closePopup();
                    return;
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                boolean gesture = false;
                try { gesture = request.hasGesture(); } catch (Exception ignored) {}
                return handleUrl(view, request.getUrl(), gesture);
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest request) {
                // 1.9.15: EasyList-style adblock (exceptions,
                // cosmetic, allowlist, first-party exemption) +
                // passive media sniffing. Background thread: read
                // cached config only, never disk (matcher rebuild
                // reads the rules file only when its key changes,
                // off the first request after a settings change).
                try {
                    if (request != null && request.getUrl() != null) {
                        String url = request.getUrl().toString();
                        if (!request.isForMainFrame()
                                && Perf.shouldSniffMedia(url)) {
                            sniffMedia(url);
                        }
                        Sandbox.Config cfg = sandboxCfg;
                        if (cfg != null && cfg.adBlock
                                && Perf.shouldBuildAdBlock(true)) {
                            AdBlock.Matcher matcher =
                                    adBlockMatcherFor(cfg);
                            if (matcher != null && matcher.shouldBlock(
                                    url, lastPageUrl,
                                    request.isForMainFrame())) {
                                countBlocked();
                                return new WebResourceResponse(
                                        "text/plain", "utf-8",
                                        new java.io.ByteArrayInputStream(
                                                new byte[0]));
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public void onReceivedHttpAuthRequest(WebView view,
                    HttpAuthHandler handler, String host, String realm) {
                // Answer ONLY a proxy auth challenge from the exact
                // configured proxy host; never leak proxy credentials
                // to a web origin asking for HTTP auth.
                Sandbox.Config cfg = sandboxCfg;
                if (cfg != null && cfg.proxyEnabled
                        && cfg.proxyUser != null
                        && !cfg.proxyUser.trim().isEmpty()
                        && host != null && cfg.proxyHost != null
                        && host.equalsIgnoreCase(cfg.proxyHost.trim())) {
                    handler.proceed(cfg.proxyUser.trim(),
                            cfg.proxyPassword == null
                                    ? "" : cfg.proxyPassword);
                    return;
                }
                super.onReceivedHttpAuthRequest(view, handler, host, realm);
            }

            @Override
            public void onReceivedError(WebView view,
                    WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request == null || !request.isForMainFrame()) return;
                if (view != webView && view != popupView) return;
                // No automatic reload/retry: the page never reloads by
                // itself in front of the user (same rule as Desktop
                // 1.8.17). Offer a manual reload/home choice once per
                // failed load; the top-bar Tải lại button also works.
                setReloading(false);
                if (loadErrorShown) return;
                loadErrorShown = true;
                try {
                    new android.app.AlertDialog.Builder(AccountActivity.this)
                            .setTitle("Trang chưa tải được")
                            .setMessage("Kiểm tra mạng rồi bấm Tải lại. "
                                    + "Tài khoản và phiên đăng nhập vẫn được giữ nguyên.")
                            .setPositiveButton("Tải lại", (d, w) -> {
                                loadErrorShown = false;
                                String u = view.getUrl();
                                if (u == null || "about:blank".equals(u)) {
                                    view.loadUrl(Store.homeUrlForSlot(
                                            AccountActivity.this, slot()));
                                } else view.reload();
                            })
                            .setNegativeButton("Trang chủ", (d, w) -> {
                                loadErrorShown = false;
                                view.loadUrl(Store.homeUrlForSlot(
                                        AccountActivity.this, slot()));
                            })
                            .setNeutralButton("Để sau", null)
                            .show();
                } catch (Exception ignored) {
                    // Activity not in foreground: leave the page as-is;
                    // manual Tải lại on return, never an auto reload.
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view,
                    android.webkit.RenderProcessGoneDetail detail) {
                // Renderer crash: recreate this view in place with
                // the same profile/cookies, but do NOT auto-load —
                // manual Tải lại only (Desktop 1.8.17 rule), so a
                // crashing page cannot reload-loop in front of the
                // user. The blank view + dialog names the choice;
                // top-bar Tải lại loads home when the URL is blank.
                try {
                    if (view == popupView) {
                        closePopup();
                    } else if (view == webView && contentBox != null) {
                        contentBox.removeView(view);
                        try { view.destroy(); } catch (Exception ignored) {}
                        webView = new WebView(AccountActivity.this);
                        contentBox.addView(webView, 0,
                                new FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT));
                        setupWebView(webView);
                        loadErrorShown = true;
                        setReloading(false);
                        updateBackState();
                        try {
                            new android.app.AlertDialog.Builder(
                                    AccountActivity.this)
                                    .setTitle("Trang đã dừng")
                                    .setMessage("Trang vừa bị dừng để bảo vệ "
                                            + "ứng dụng. Phiên đăng nhập vẫn "
                                            + "được giữ nguyên — bấm Tải lại "
                                            + "khi sẵn sàng.")
                                    .setPositiveButton("Tải lại", (d, w) -> {
                                        loadErrorShown = false;
                                        webView.loadUrl(Store.homeUrlForSlot(
                                                AccountActivity.this, slot()));
                                    })
                                    .setNegativeButton("Để sau", null)
                                    .show();
                        } catch (Exception ignored) {
                            // Not foreground: blank view waits for the
                            // manual top-bar Tải lại, no auto load.
                        }
                    }
                } catch (Exception ignored) {}
                return true;
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(view, Uri.parse(url));
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (view == webView || view == popupView) { setReloading(false); updateBackState(); }
                loadErrorShown = false;
                scrubPageIdentity(view);
                injectSandboxScripts(view, false, url);
                long nowMs = System.currentTimeMillis();
                if (nowMs - lastCookieFlushAt > 30000) {
                    lastCookieFlushAt = nowMs;
                    CookieManager.getInstance().flush();
                }
                // Background tabs: no auto-approve/auto-download
                // script injection (active tab only); their
                // download listener still notifies the user.
                if (view == webView || view == popupView) {
                    injectPageScripts(view, true);
                }
                if (view == webView) {
                    saveStateGuarded(url, view.getTitle());
                    syncActiveTabFromView();
                    persistTabs();
                    rebuildTabStrip();
                    restoreDraftOnce(view);
                    if (url != null && url.startsWith("http")) {
                        updateTaskDescription();
                        // Page ready (incl. after login): read token %
                        // in the background, throttled by cache age.
                        if (tokenResumed) scheduleTokenScan(0);
                    }
                }
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                super.doUpdateVisitedHistory(view, url, isReload);
                if (url != null && url.startsWith("http") && view == webView) {
                    saveStateGuarded(url, null);
                    if (tabState != null && tabState.active() != null
                            && !url.equals(tabState.active().url)) {
                        tabState.active().url = url;
                        persistTabs();
                    }
                }
                // SPA route: scripts persist; never re-inject/poll.
                updateBackState();
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler,
                                           android.net.http.SslError error) {
                handler.cancel();
                Toast.makeText(AccountActivity.this,
                        "Chứng chỉ không hợp lệ, đã chặn",
                        Toast.LENGTH_LONG).show();
            }
        });

        view.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (view != webView) return;
                if (newProgress >= 100) {
                    progress.setVisibility(View.GONE);
                    setReloading(false);
                } else {
                    if (progress.getVisibility() != View.VISIBLE) {
                        progress.setVisibility(View.VISIBLE);
                    }
                    if (Math.abs(newProgress - progress.getProgress()) >= 2) {
                        progress.setProgress(newProgress);
                    }
                }
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog,
                    boolean isUserGesture, android.os.Message resultMsg) {
                // 1.8.9: real popup window in the SAME account
                // profile (same process/data-dir => same cookies),
                // opener preserved for OAuth postMessage. The old
                // code destroyed the child and loaded its URL in the
                // main view, which broke Google sign-in popups.
                closePopup();
                WebView child = new WebView(AccountActivity.this);
                popupView = child;
                setupWebView(child);
                child.setDownloadListener((url, ua, cd, mime, len) ->
                        startManualDownload(child, url, null, mime, cd));
                popupBox = new FrameLayout(AccountActivity.this);
                popupBox.setBackgroundColor(Ui.bg(AccountActivity.this));
                LinearLayout popupRoot = new LinearLayout(AccountActivity.this);
                popupRoot.setOrientation(LinearLayout.VERTICAL);
                LinearLayout popupBar = new LinearLayout(AccountActivity.this);
                popupBar.setOrientation(LinearLayout.HORIZONTAL);
                popupBar.setGravity(Gravity.CENTER_VERTICAL);
                popupBar.setPadding(Ui.dp(AccountActivity.this, 8),
                        Ui.dp(AccountActivity.this, 4),
                        Ui.dp(AccountActivity.this, 8),
                        Ui.dp(AccountActivity.this, 4));
                TextView popupTitle = Ui.label(AccountActivity.this,
                        "Đăng nhập", 15, Ui.text(AccountActivity.this), true);
                popupBar.addView(popupTitle, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                popupBar.addView(Ui.iconButton(AccountActivity.this,
                        R.drawable.ic_refresh, "Tải lại",
                        Ui.text(AccountActivity.this),
                        v -> child.reload()));
                popupBar.addView(Ui.iconButton(AccountActivity.this,
                        R.drawable.ic_x, "Đóng",
                        Ui.text(AccountActivity.this),
                        v -> closePopup()));
                popupRoot.addView(popupBar);
                popupRoot.addView(child, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
                popupBox.addView(popupRoot, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                if (contentBox != null) {
                    contentBox.addView(popupBox, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
                }
                WebView.WebViewTransport transport =
                        (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(child);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public void onCloseWindow(WebView window) {
                if (window == popupView) closePopup();
            }

            @Override
            public boolean onJsConfirm(WebView view, String url,
                    String message, android.webkit.JsResult result) {
                Store.Account account = Store.loadAccount(
                        AccountActivity.this, slot());
                if (ApprovePolicy.mayAutoApprove(account.approveMode,
                        account.silentApprove, message)) {
                    AutoLog.add(AccountActivity.this, slot(), "approve",
                            "Đã tự duyệt hộp thoại: "
                                    + Scheduler.snippet(message));
                    showStatusChip("Đã tự duyệt", 1800);
                    result.confirm();
                    return true;
                }
                // Payment/irreversible, or auto-approve off: the dialog
                // stays visible for the user (default handling).
                return super.onJsConfirm(view, url, message, result);
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    Intent intent = params.createIntent();
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    startActivityForResult(intent, REQ_FILE_CHOOSER);
                } catch (Exception e) {
                    fileCallback = null;
                    callback.onReceiveValue(null);
                    Toast.makeText(AccountActivity.this,
                            "Không mở được trình chọn tệp", Toast.LENGTH_SHORT).show();
                    return false;
                }
                return true;
            }

            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                // Media/protected-media only for trusted sign-in/app
                // origins (Google, Muse, Meta, ...).
                String origin = request.getOrigin() == null ? ""
                        : request.getOrigin().toString();
                if (!isTrustedOrigin(origin)) {
                    request.deny();
                    return;
                }
                List<String> needed = new ArrayList<>();
                for (String res : request.getResources()) {
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)
                            && checkSelfPermission(Manifest.permission.CAMERA)
                            != PackageManager.PERMISSION_GRANTED) {
                        needed.add(Manifest.permission.CAMERA);
                    }
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)
                            && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                            != PackageManager.PERMISSION_GRANTED) {
                        needed.add(Manifest.permission.RECORD_AUDIO);
                    }
                }
                if (needed.isEmpty()) {
                    request.grant(request.getResources());
                } else {
                    pendingPermission = request;
                    pendingAndroidPermissions = needed.toArray(new String[0]);
                    requestPermissions(pendingAndroidPermissions, REQ_WEB_PERMISSIONS);
                }
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest request) {
                if (pendingPermission == request) pendingPermission = null;
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin,
                    GeolocationPermissions.Callback callback) {
                Ui.sheet(AccountActivity.this, R.drawable.ic_location,
                        "Chia sẻ vị trí?",
                        origin + " muốn biết vị trí của bạn.", null,
                        java.util.Arrays.asList(
                                new Ui.Action(R.drawable.ic_x, "Từ chối",
                                        false, false,
                                        () -> callback.invoke(origin, false, false)),
                                Ui.primary(R.drawable.ic_check, "Cho phép",
                                        () -> callback.invoke(origin, true, false))))
                        .setOnCancelListener(
                                d -> callback.invoke(origin, false, false));
            }
        });

        // 1.9.14 long-press a link: Mở trong thẻ mới (same
        // account login/sandbox/proxy, cap 8 enforced in newTab).
        view.setOnLongClickListener(v -> {
            try {
                WebView.HitTestResult hit = view.getHitTestResult();
                if (hit != null
                        && (hit.getType()
                                == WebView.HitTestResult.SRC_ANCHOR_TYPE
                            || hit.getType()
                                == WebView.HitTestResult
                                        .SRC_IMAGE_ANCHOR_TYPE)
                        && hit.getExtra() != null
                        && hit.getExtra().startsWith("http")) {
                    final String link = hit.getExtra();
                    new android.app.AlertDialog.Builder(this)
                            .setTitle(link)
                            .setItems(new String[]{
                                    "Mở trong thẻ mới",
                                    "Mở tại thẻ này"}, (d, which) -> {
                                if (which == 0) newTab(link);
                                else loadUrlWithSandboxHeaders(
                                        view, link);
                            })
                            .show();
                    return true;
                }
            } catch (Exception ignored) {}
            return false;
        });
        view.setDownloadListener((url, userAgent, contentDisposition,
                mimeType, contentLength) -> {
            if (url != null && (url.startsWith("blob:")
                    || url.startsWith("data:"))) {
                streamBlobInPage(view, url, null);
                return;
            }
            startManualDownload(view, url, null, mimeType, contentDisposition);
        });
    }

    /** Put a saved composer draft back (cold start only, empty composer). */
    private void restoreDraftOnce(WebView view) {
        if (pendingDraft == null || pendingDraft.trim().isEmpty()) return;
        final String draft = pendingDraft;
        pendingDraft = "";
        String script = "(function(){var t=" + AutoEngine.jsQuote(draft) + ";"
                + "var nodes=document.querySelectorAll('textarea,[contenteditable=\"true\"],[role=\"textbox\"]');"
                + "for(var i=0;i<nodes.length;i++){var el=nodes[i];"
                + "var r=el.getBoundingClientRect();if(r.width<40||r.height<10)continue;"
                + "var v=(el.value!==undefined?el.value:(el.innerText||''))||'';"
                + "if(v.trim().length>0)return 'kept';"
                + "el.focus();"
                + "if(el.tagName==='TEXTAREA'||el.tagName==='INPUT'){"
                + "var proto=el.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;"
                + "Object.getOwnPropertyDescriptor(proto,'value').set.call(el,t);"
                + "el.dispatchEvent(new Event('input',{bubbles:true}));"
                + "}else{document.execCommand('insertText',false,t);}"
                + "return 'restored';}"
                + "return 'no-composer';})();";
        view.evaluateJavascript(script, value -> {
            if (value != null && value.contains("restored")) {
                Store.saveDraft(AccountActivity.this, slot(), "");
            } else if (value != null && value.contains("no-composer")) {
                pendingDraft = draft; // composer not rendered yet; retry next finish
            }
        });
    }

    /** Snapshot the composer draft so leaving/killing never loses it. */
    private void snapshotDraft() {
        final WebView view = webView;
        if (view == null) return;
        String script = "(function(){"
                + "var nodes=document.querySelectorAll('textarea,[contenteditable=\"true\"],[role=\"textbox\"]');"
                + "var best='';"
                + "for(var i=0;i<nodes.length;i++){var el=nodes[i];"
                + "var v=(el.value!==undefined?el.value:(el.innerText||''))||'';"
                + "if(v.trim().length>best.trim().length)best=v;}"
                + "return best;})();";
        try {
            view.evaluateJavascript(script, value -> {
                if (value == null || "null".equals(value)) return;
                try {
                    String draft = new org.json.JSONTokener(value).nextValue().toString();
                    if (view == webView) {
                        Store.saveDraft(AccountActivity.this, slot(), draft);
                    }
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    /** Manual download in the background with a small chip (never a
     *  modal/sheet); always runs — the auto toggle only governs
     *  automatic downloads. Source view supplies referer/UA and is the
     *  page a blob:/data: payload lives in. */
    private void startManualDownload(String url, String suggested,
            String mime, String contentDisposition) {
        startManualDownload(webView, url, suggested, mime, contentDisposition);
    }

    private void startManualDownload(WebView source, String url,
            String suggested, String mime, String contentDisposition) {
        if (url == null) return;
        WebView src = source != null ? source : webView;
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            streamBlobInPage(src, url, suggested);
            return;
        }
        String referer = src != null ? src.getUrl() : null;
        String ua = src != null
                ? src.getSettings().getUserAgentString() : null;
        // 1.9.7 silent: nothing in-app; Downloader posts the shade
        // notification at tap time. No chip, no auto-installer.
        String saved = Downloader.enqueueManual(this, slot(), url, suggested,
                mime, ua, contentDisposition, referer, null);
        if (saved != null) {
            AutoLog.add(this, slot(), "download", "Tải tệp: " + saved);
        } else {
            Notify.showDownloadError(this,
                    Downloader.nextNotifyId(slot()), slot(),
                    "Tải tệp thất bại",
                    (suggested != null ? suggested : url)
                            + " — liên kết tệp không hợp lệ",
                    url, suggested);
        }
    }

    /** Ask the page to stream a blob:/data: payload to the bridge. */
    private void streamBlobInPage(WebView view, String url, String name) {
        if (view == null) return;
        String script = "(function(){if(window.__muselehaDlHandle){"
                + "window.__muselehaDlHandle(" + AutoEngine.jsQuote(url)
                + "," + AutoEngine.jsQuote(name == null ? "" : name)
                + ");return 'ok';}return 'no-handler';})();";
        view.evaluateJavascript(script, value -> {
            if (value == null || !value.contains("ok")) {
                // Handler not injected yet: inject, then retry once.
                view.evaluateJavascript(DownloadScript.script(), v2 ->
                        view.evaluateJavascript(script, v3 -> {
                            if (v3 == null || !v3.contains("ok")) {
                                Notify.showDownloadError(
                                        AccountActivity.this,
                                        Downloader.nextNotifyId(slot()),
                                        slot(), "Tải tệp thất bại",
                                        (name != null ? name : "Tệp")
                                                + " — tải thất bại",
                                        null, name);
                            }
                        }));
            }
        });
    }

    /** Small brief status chip (auto-approve / needs-user): never a
     *  modal, sheet, toast or notification for a silent approval. */
    private void showStatusChip(String label, long showMs) {
        if (isFinishing() || isDestroyed() || contentBox == null) return;
        if (statusChip == null) {
            statusChip = new LinearLayout(this);
            statusChip.setOrientation(LinearLayout.HORIZONTAL);
            statusChip.setGravity(android.view.Gravity.CENTER_VERTICAL);
            int pad = Ui.dp(this, 12);
            statusChip.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 8));
            statusChip.setBackground(Ui.rounded(Ui.cardColor(this),
                    Ui.dp(this, 16)));
            statusChip.setElevation(Ui.dp(this, 6));
            statusText = Ui.label(this, label, 13, Ui.text(this), true);
            statusText.setMaxLines(1);
            statusText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            statusChip.addView(statusText);
        }
        if (statusChip.getParent() != contentBox) {
            if (statusChip.getParent() instanceof ViewGroup) {
                ((ViewGroup) statusChip.getParent()).removeView(statusChip);
            }
            FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.BOTTOM
                            | android.view.Gravity.CENTER_HORIZONTAL);
            int m = Ui.dp(this, 12);
            flp.setMargins(m, 0, m, Ui.dp(this, 76));
            contentBox.addView(statusChip, flp);
        }
        statusText.setText(label);
        statusChip.setVisibility(View.VISIBLE);
        statusChip.bringToFront();
        statusChip.removeCallbacks(hideStatusChip);
        statusChip.postDelayed(hideStatusChip, showMs);
    }

    private void closePopup() {
        try {
            if (popupBox != null && popupBox.getParent() instanceof ViewGroup) {
                ((ViewGroup) popupBox.getParent()).removeView(popupBox);
            }
        } catch (Exception ignored) {}
        popupBox = null;
        if (popupView != null) {
            try { popupView.destroy(); } catch (Exception ignored) {}
            popupView = null;
        }
        // Cookies from the popup landed in this account profile.
        // No automatic reload of a main page still sitting on a
        // sign-in screen (Desktop 1.8.17 rule): name the manual
        // top-bar Tải lại instead of reloading by itself.
        try {
            String u = webView == null ? null : webView.getUrl();
            if (u != null && (u.contains("accounts.google.com")
                    || u.contains("/login") || u.contains("/signin"))) {
                Toast.makeText(this,
                        "Đã đóng cửa sổ đăng nhập — bấm Tải lại để vào",
                        Toast.LENGTH_SHORT).show();
            }
        } catch (Exception ignored) {}
    }

    static boolean isTrustedOrigin(String origin) {
        if (origin == null) return false;
        String host;
        try { host = Uri.parse(origin).getHost(); }
        catch (Exception e) { return false; }
        if (host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        String[] suffixes = {"muse.ai", "meta.com", "facebook.com",
                "instagram.com", "google.com", "googleapis.com",
                "gstatic.com", "youtube.com", "apple.com", "microsoft.com",
                "microsoftonline.com", "live.com"};
        for (String suf : suffixes) {
            if (host.equals(suf) || host.endsWith("." + suf)) return true;
        }
        String first = host.split("\\.")[0];
        return host.split("\\.").length > 2
                && java.util.Arrays.asList("accounts", "login", "auth",
                        "oauth", "signin", "sign-in", "sso", "id")
                        .contains(first);
    }


    // ---------- per-profile sandbox (1.9.12) ----------
    // Boundary: this slot's own process + WebView data directory.
    // Everything below reads/writes only this slot's config and
    // this process's WebViews; no other account is touched.

    /** Apply identity/viewport/images/cookies to one WebView. */
    private void applySandboxToView(WebView view, Sandbox.Config cfg) {
        if (view == null || cfg == null) return;
        try {
            WebSettings s = view.getSettings();
            String ua = Sandbox.resolveUa(cfg.uaPreset, cfg.desktopSite,
                    originalUa);
            if (ua != null) s.setUserAgentString(ua);
            // Desktop site: desktop UA (above) + wide viewport and
            // overview. Both stay on when off too — that is the
            // pre-1.9.12 layout Muse pages were tuned for; the
            // toggle's visible change is the desktop identity.
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);
            s.setBlockNetworkImage(cfg.noImages);
            s.setLoadsImagesAutomatically(!cfg.noImages);
            CookieManager.getInstance().setAcceptThirdPartyCookies(
                    view, !cfg.blockThirdPartyCookies);
            if (bridge != null && view == webView) {
                bridge.setUserAgent(s.getUserAgentString());
            }
        } catch (Exception ignored) {
        }
    }

    /** Real per-account proxy via ProxyController (1.9.13).
     *  Process-wide override == per-account in this slot's own
     *  process. Logs + chips the settled state once per config:
     *  Đã áp dụng / Không hỗ trợ trên máy này / thất bại. */
    private void applySandboxProxy(Sandbox.Config cfg) {
        if (cfg == null) return;
        SandboxProxy.apply(cfg, () -> {
            if (!cfg.proxyEnabled) return;
            String logKey = cfg.key() + "|" + SandboxProxy.state();
            if (logKey.equals(proxyLoggedKey)) return;
            proxyLoggedKey = logKey;
            AutoLog.add(this, slot(), "sandbox",
                    SandboxProxy.statusLabel() + " · "
                            + Sandbox.proxySummary(cfg));
            if (SandboxProxy.state()
                    != SandboxProxy.STATE_APPLIED) {
                runOnUiThread(() -> showStatusChip(
                        SandboxProxy.statusLabel(), 3000));
            }
        });
    }

    /** Register the identity/privacy script at document start
     *  (before the page's own scripts) where the WebView
     *  provider supports DOCUMENT_START_SCRIPT. Re-registers
     *  when the sandbox config changes; the onPageStarted
     *  fallback injection stays for unsupported devices and is
     *  idempotent where both run. */
    private void registerDocumentStart(WebView view,
                                       Sandbox.Config cfg) {
        if (view == null || cfg == null) return;
        try {
            if (!WebViewFeature.isFeatureSupported(
                    WebViewFeature.DOCUMENT_START_SCRIPT)) {
                return;
            }
            String ua = view.getSettings().getUserAgentString();
            String script = Sandbox.documentStartScript(cfg, ua);
            String key = cfg.key() + "|" + ua;
            if (key.equals(docStartKeys.get(view))) return;
            ScriptHandler old = docStartHandlers.remove(view);
            if (old != null) {
                try { old.remove(); } catch (Exception ignored) {}
            }
            docStartKeys.put(view, key);
            if (script.isEmpty()) return;
            ScriptHandler handler = WebViewCompat
                    .addDocumentStartJavaScript(view, script,
                            java.util.Collections.singleton("*"));
            docStartHandlers.put(view, handler);
        } catch (Throwable ignored) {
            // Feature probe said yes but registration failed:
            // fallback injection still covers identity.
        }
    }

    /** Page-level sandbox JS: identity/userAgentData, DNT/GPC,
     *  timezone, dark pages, unlock copying. includeOff also sends
     *  the removal scripts (used when a toggle was just turned off
     *  on a live page; fresh loads skip them). */
    private void injectSandboxScripts(WebView view, boolean includeOff) {
        injectSandboxScripts(view, includeOff,
                view == null ? null : view.getUrl());
    }

    private void injectSandboxScripts(WebView view, boolean includeOff,
                                      String url) {
        Sandbox.Config cfg = sandboxCfg;
        if (view == null || cfg == null) return;
        if (url == null || !(url.startsWith("http://")
                || url.startsWith("https://"))) return;
        StringBuilder js = new StringBuilder();
        String effectiveUa = null;
        try {
            effectiveUa = view.getSettings().getUserAgentString();
        } catch (Exception ignored) {
        }
        js.append(Sandbox.identityScript(cfg.uaPreset, cfg.desktopSite,
                effectiveUa));
        js.append(Sandbox.doNotTrackScript(cfg.doNotTrack));
        js.append(Sandbox.timezoneScript(cfg.timezoneId));
        if (cfg.darkPages || includeOff) {
            js.append(Sandbox.darkPagesScript(cfg.darkPages));
        }
        if (cfg.unlockCopy || includeOff) {
            js.append(Sandbox.unlockCopyScript(cfg.unlockCopy));
        }
        if (cfg.adBlock) {
            String css = adBlockMatcherFor(cfg)
                    .cosmeticScript(Sandbox.hostOf(url));
            if (css.length() <= Perf.COSMETIC_CSS_BUDGET) {
                js.append(css);
            }
        }
        if (js.length() == 0) return;
        try {
            view.evaluateJavascript(js.toString(), null);
        } catch (Exception ignored) {
        }
    }

    /** Settings changed (possibly in another process): apply the new
     *  sandbox to the live views without reloading the page. UA /
     *  cookie / image changes take full effect on the next load;
     *  JS-level changes apply immediately. */
    private void refreshSandboxIfChanged() {
        try {
            Sandbox.Config cfg = Store.effectiveSandbox(this,
                    Store.loadAccount(this, slot()));
            if (cfg.key().equals(sandboxKeyApplied)) {
                sandboxCfg = cfg;
                return;
            }
            sandboxCfg = cfg;
            sandboxKeyApplied = cfg.key();
            for (WebView v : tabViews.values()) {
                applySandboxToView(v, cfg);
                registerDocumentStart(v, cfg);
            }
            applySandboxToView(popupView, cfg);
            applySandboxProxy(cfg);
            registerDocumentStart(popupView, cfg);
            injectSandboxScripts(webView, true);
            injectSandboxScripts(popupView, true);
        } catch (Exception ignored) {
        }
    }

    /** Main-frame load with DNT/GPC headers when enabled. Only for
     *  loads we initiate; reload() and subresources cannot carry
     *  extra headers (JS navigator override covers the signal). */
    private void loadUrlWithSandboxHeaders(WebView view, String url) {
        if (view == null || url == null) return;
        Sandbox.Config cfg = sandboxCfg;
        String[][] headers = cfg == null
                ? new String[0][]
                : Sandbox.doNotTrackHeaders(cfg.doNotTrack);
        if (headers.length == 0) {
            view.loadUrl(url);
            return;
        }
        Map<String, String> map = new java.util.HashMap<>();
        for (String[] h : headers) map.put(h[0], h[1]);
        view.loadUrl(url, map);
    }

    /** Lazy adblock matcher: bundled curated rules + downloaded
     *  list (user URL), rebuilt only when allowlist/rules change.
     *  Zero work when adblock is off (never called then). */
    private volatile boolean adBlockReloading;

    private AdBlock.Matcher adBlockMatcherFor(Sandbox.Config cfg) {
        String key = (cfg.adBlockAllowlist == null ? ""
                : cfg.adBlockAllowlist) + "|"
                + Store.adBlockRulesFile(this).lastModified();
        AdBlock.Matcher m = adBlockMatcher;
        if (m != null && key.equals(adBlockMatcherKey)) return m;
        if (m == null) {
            // First build: bundled rules only (no disk on the
            // intercept thread); downloaded list merges async.
            m = new AdBlock.Matcher(
                    AdBlock.parse(AdBlock.BUNDLED_RULES),
                    AdBlock.parseAllowlist(cfg.adBlockAllowlist));
            adBlockMatcher = m;
            adBlockMatcherKey = "";
        }
        if (!adBlockReloading) {
            adBlockReloading = true;
            final String wantKey = key;
            final String allow = cfg.adBlockAllowlist;
            new Thread(() -> {
                try {
                    String custom = Store.loadAdBlockRules(
                            AccountActivity.this);
                    AdBlock.Rules rules = AdBlock.parse(
                            AdBlock.BUNDLED_RULES + "\n" + custom);
                    adBlockMatcher = new AdBlock.Matcher(rules,
                            AdBlock.parseAllowlist(allow));
                    adBlockMatcherKey = wantKey;
                } finally {
                    adBlockReloading = false;
                }
            }, "museleha-adblock-load").start();
        }
        return m;
    }

    private void sniffMedia(String url) {
        if (MediaSniff.isYoutubeUrl(url)
                || MediaSniff.isYoutubeUrl(lastPageUrl)) return;
        synchronized (sniffedMedia) {
            for (MediaSniff.Item it : sniffedMedia) {
                if (it.url.equals(url)) return;
            }
            MediaSniff.Item it = new MediaSniff.Item();
            it.url = url;
            it.kind = MediaSniff.classify(url, null);
            it.pageUrl = lastPageUrl;
            sniffedMedia.add(it);
            while (sniffedMedia.size() > 80) sniffedMedia.remove(0);
        }
    }

    private void countBlocked() {
        int pending = blockedPending.incrementAndGet();
        long now = System.currentTimeMillis();
        if (pending >= 20 || now - lastBlockedFlushAt > 30000) {
            flushBlocked();
        }
    }

    private void flushBlocked() {
        int pending = blockedPending.getAndSet(0);
        lastBlockedFlushAt = System.currentTimeMillis();
        if (pending > 0) Store.addBlocked(this, slot(), pending);
    }

    // ---------- page tools (menu, per account) ----------

    private WebView pageToolView() {
        return popupView != null ? popupView : webView;
    }

    private void readerMode() {
        WebView view = pageToolView();
        if (view == null) return;
        view.evaluateJavascript(Sandbox.readerScript(), value -> {
            if (value != null && value.contains("empty")) {
                Toast.makeText(this, "Trang này chưa có nội dung để đọc gọn",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void printPage() {
        WebView view = pageToolView();
        if (view == null) return;
        try {
            String title = view.getTitle();
            String jobName = "MuseLEHA"
                    + (title == null || title.trim().isEmpty()
                            ? "" : " - " + title.trim());
            if (jobName.length() > 80) jobName = jobName.substring(0, 80);
            PrintManager pm = (PrintManager) getSystemService(
                    PRINT_SERVICE);
            PrintDocumentAdapter adapter =
                    view.createPrintDocumentAdapter(jobName);
            pm.print(jobName, adapter,
                    new PrintAttributes.Builder().build());
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được in / lưu PDF",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void translatePage() {
        WebView view = pageToolView();
        String url = view == null ? null : view.getUrl();
        String translate = Sandbox.translateUrl(url);
        if (translate == null) {
            Toast.makeText(this, "Trang này không dịch được",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW,
                    Uri.parse(translate));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được Google Dịch",
                    Toast.LENGTH_SHORT).show();
        }
    }

    static void applyConfigToAccount(Store.Account a,
                                     Sandbox.Config c) {
        a.sandboxUaPreset = c.uaPreset;
        a.desktopSite = c.desktopSite;
        a.proxyEnabled = c.proxyEnabled;
        a.proxyType = c.proxyType;
        a.proxyHost = c.proxyHost;
        a.proxyPort = c.proxyPort;
        a.proxyUser = c.proxyUser;
        a.proxyPassword = c.proxyPassword;
        a.proxyPasswordEnc = "";
        a.blockThirdPartyCookies = c.blockThirdPartyCookies;
        a.doNotTrack = c.doNotTrack;
        a.sandboxTimezone = c.timezoneId;
        a.adBlock = c.adBlock;
        a.adBlockAllowlist = c.adBlockAllowlist;
        a.adBlockUpdateUrl = c.adBlockUpdateUrl;
        a.darkPages = c.darkPages;
        a.noImages = c.noImages;
        a.unlockCopy = c.unlockCopy;
    }

    /** Persist one page-tool toggle on a fresh account copy, then
     *  apply it live. Returns the updated config. */
    private Sandbox.Config savePageToolToggle(
            java.util.function.Consumer<Store.Account> change) {
        Store.Account account = Store.loadAccount(this, slot());
        if (!account.sandboxOverride) {
            // Page tools are per-account: fork the effective
            // (profile) config into a private override first so
            // nothing else changes, then apply the toggle.
            applyConfigToAccount(account,
                    Store.effectiveSandbox(this, account));
            account.sandboxOverride = true;
        }
        change.accept(account);
        Store.saveAccount(this, account);
        Sandbox.Config cfg = account.sandboxConfig();
        sandboxCfg = cfg;
        sandboxKeyApplied = cfg.key();
        return cfg;
    }

    private void toggleDarkPages(boolean on) {
        savePageToolToggle(a -> a.darkPages = on);
        injectSandboxScripts(pageToolView(), true);
    }

    private void toggleNoImages(boolean on) {
        Sandbox.Config cfg = savePageToolToggle(a -> a.noImages = on);
        applySandboxToView(webView, cfg);
        applySandboxToView(popupView, cfg);
        if (on) {
            Toast.makeText(this,
                    "Đã tắt ảnh · ảnh đã tải vẫn hiện tới lần tải lại",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleUnlockCopy(boolean on) {
        savePageToolToggle(a -> a.unlockCopy = on);
        injectSandboxScripts(pageToolView(), true);
    }

    /** Remove embedded-shell identity signals a page can read.
     *  navigator.webdriver is false in normal Chrome; window.process
     *  /require/module do not exist there. Honest limit: Google may
     *  still refuse sign-in in any embedded shell. */
    private void scrubPageIdentity(WebView view) {
        try {
            view.evaluateJavascript("(function(){try{"
                    + "Object.defineProperty(navigator,'webdriver',"
                    + "{get:function(){return false;},configurable:true});"
                    + "}catch(e){}try{"
                    + "['process','require','module','Buffer','global']"
                    + ".forEach(function(k){try{delete window[k];}catch(e){}});"
                    + "}catch(e){}})()", null);
        } catch (Exception ignored) {}
    }

    /** @return true if handled outside the WebView. */
    private boolean handleUrl(WebView view, Uri uri) {
        return handleUrl(view, uri, false);
    }

    private boolean handleUrl(WebView view, Uri uri, boolean hasGesture) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        if (scheme == null) return false;
        String urlStr = uri.toString();
        if ("blob".equals(scheme) || "data".equals(scheme)) {
            streamBlobInPage(view, urlStr, null);
            return true;
        }
        // Drive file anywhere (incl. inside Drive): one tap downloads
        // silently. Folders stay browsable (isDriveFileUrl excludes
        // them). Docs/Sheets/Slides export directly via DriveLinks.
        if (("http".equals(scheme) || "https".equals(scheme))
                && DriveLinks.isDriveFileUrl(urlStr)) {
            String suggested = null;
            String cur = view.getUrl();
            boolean onDrive = cur != null && DriveLinks.isDriveUrl(cur);
            String title = view.getTitle();
            if (onDrive && title != null && title.contains(".")) {
                suggested = title.replaceAll(
                        "(?i)\\s*[-–|]\\s*Google Drive.*$", "").trim();
            }
            startManualDownload(view, urlStr, suggested, null, null);
            if (view == popupView) closePopup();
            return true;
        }
        if (("http".equals(scheme) || "https".equals(scheme))
                && FileNames.isDownloadUrl(urlStr)
                && !urlStr.equals(view.getUrl())) {
            startManualDownload(view, urlStr, null, null, null);
            if (view == popupView) closePopup();
            return true;
        }
        switch (scheme) {
            case "http":
            case "https": {
                // 1.9.7 external links: a user tap to a non-Muse,
                // non-auth host opens the system browser; internal
                // Muse/auth navigation and redirects stay in-app.
                if (hasGesture && ExternalLinks.isExternal(urlStr,
                        view.getUrl())) {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);
                        return true;
                    } catch (Exception ignored) {
                        return false;
                    }
                }
                return false;
            }
            case "about":
            case "javascript":
                return false;
            case "intent": {
                try {
                    Intent intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME);
                    String fallback = intent.getStringExtra("browser_fallback_url");
                    try {
                        startActivity(intent);
                    } catch (Exception e) {
                        if (fallback != null) view.loadUrl(fallback);
                    }
                } catch (Exception ignored) {
                }
                return true;
            }
            default: {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(this, "Không có ứng dụng mở liên kết này",
                            Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        }
    }


    // ---------- 1.9.15 page editor / media / burn ----------

    /** Playful local-only page editor; script loads only now. */
    private void openPageEditor() {
        WebView view = pageToolView();
        if (view == null) return;
        editorOpen = true;
        // Screenshot hook used by the editor toolbar button.
        view.evaluateJavascript(
                "window.__muselehaEditorShot=function(){"
                        + "if(window.MuseLEHA&&"
                        + "window.MuseLEHA.editorScreenshot)"
                        + "window.MuseLEHA.editorScreenshot();};",
                null);
        view.evaluateJavascript(PageEditor.script(), value ->
                Toast.makeText(this, PageEditor.LABEL,
                        Toast.LENGTH_LONG).show());
    }

    /** Capture the edited page to a PNG, save + share sheet. */
    public void editorScreenshot() {
        // Bridge is page-visible: only honour it while the user
        // actually has the editor open on this account.
        if (!editorOpen) return;
        WebView view = pageToolView();
        if (view == null) return;
        view.evaluateJavascript(
                PageEditor.command("hide-bar", ""), v ->
                view.postDelayed(() -> {
                    try {
                        android.graphics.Bitmap bmp =
                                android.graphics.Bitmap.createBitmap(
                                        Math.max(1, view.getWidth()),
                                        Math.max(1, view.getHeight()),
                                        android.graphics.Bitmap.Config
                                                .ARGB_8888);
                        android.graphics.Canvas canvas =
                                new android.graphics.Canvas(bmp);
                        view.draw(canvas);
                        File tmp = new File(getCacheDir(),
                                "museleha-edit-" + System.currentTimeMillis()
                                        + ".png");
                        try (java.io.FileOutputStream out =
                                     new java.io.FileOutputStream(tmp)) {
                            bmp.compress(android.graphics.Bitmap
                                    .CompressFormat.PNG, 100, out);
                        }
                        view.evaluateJavascript(
                                PageEditor.command("show-bar", ""), null);
                        Downloader.saveTempFile(this, slot(), tmp,
                                "MuseLEHA-chinh-sua-trang.png",
                                "image/png", null);
                        Toast.makeText(this,
                                "Đã chụp trang đã sửa vào Downloads",
                                Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        view.evaluateJavascript(
                                PageEditor.command("show-bar", ""), null);
                        Toast.makeText(this, "Chưa chụp được trang",
                                Toast.LENGTH_SHORT).show();
                    }
                }, 120));
    }

    private String currentUa() {
        try {
            return webView == null ? ""
                    : webView.getSettings().getUserAgentString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Media sheet: sniffed + page-extracted streams, quality
     *  picker (highest first), audio-only, image batch, channel
     *  batch, queue manager. */
    private void openMediaSheet() {
        WebView view = pageToolView();
        if (view == null) return;
        if (MediaSniff.isYoutubeUrl(view.getUrl())) {
            Toast.makeText(this, "Tải YouTube chưa có trong bản "
                    + "này (đã ghi nhận) — tải media trang khác "
                    + "vẫn dùng bình thường",
                    Toast.LENGTH_LONG).show();
            return;
        }
        view.evaluateJavascript(MediaSniff.extractionScript(), value -> {
            List<MediaSniff.Item> items = new ArrayList<>();
            synchronized (sniffedMedia) {
                items.addAll(sniffedMedia);
            }
            items.addAll(parseExtractedMedia(value, view.getUrl()));
            items = MediaSniff.dedupe(items, 80);
            showMediaList(items, view.getUrl());
        });
    }

    private List<MediaSniff.Item> parseExtractedMedia(String json,
                                                      String pageUrl) {
        List<MediaSniff.Item> out = new ArrayList<>();
        if (json == null) return out;
        try {
            String text = json.trim();
            if (text.startsWith("\"")) {
                text = new org.json.JSONArray("[" + text + "]")
                        .optString(0, "[]");
            }
            org.json.JSONArray arr = new org.json.JSONArray(text);
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                MediaSniff.Item it = new MediaSniff.Item();
                it.url = o.optString("url", "");
                String kind = o.optString("kind", "");
                it.kind = "hls".equals(kind) ? MediaSniff.Kind.HLS
                        : "dash".equals(kind) ? MediaSniff.Kind.DASH
                        : "audio".equals(kind) ? MediaSniff.Kind.AUDIO
                        : "image".equals(kind) ? MediaSniff.Kind.IMAGE
                        : MediaSniff.Kind.VIDEO;
                it.audioOnly = it.kind == MediaSniff.Kind.AUDIO;
                it.label = o.optString("label", "");
                it.watermarked = o.optBoolean("watermarked", false);
                it.pageUrl = pageUrl == null ? "" : pageUrl;
                if (!it.url.isEmpty()) out.add(it);
            }
        } catch (Exception ignored) {}
        return out;
    }

    private void showMediaList(List<MediaSniff.Item> items,
                               String pageUrl) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        final android.app.AlertDialog[] holder =
                new android.app.AlertDialog[1];
        java.util.function.Consumer<Runnable> go = action -> {
            if (holder[0] != null) holder[0].dismiss();
            action.run();
        };
        content.addView(Ui.groupTitle(this, R.drawable.ic_download,
                "Tải media · công khai, không phá DRM/khoá đăng nhập"));
        LinearLayout card = Ui.card(this);
        List<MediaSniff.Item> sorted = MediaSniff.sortByQuality(items);
        MediaSniff.Item best = MediaSniff.pickHighest(items);
        MediaSniff.Item audio = MediaSniff.pickAudioOnly(items);
        List<MediaSniff.Item> images = new ArrayList<>();
        for (MediaSniff.Item it : items) {
            if (it.kind == MediaSniff.Kind.IMAGE) images.add(it);
        }
        if (best != null) {
            final MediaSniff.Item b = best;
            card.addView(Ui.menuRow(this, R.drawable.ic_play,
                    "Tải nét nhất (" + b.qualityLabel() + ")",
                    b.kind + MediaSniff.watermarkLabel(b),
                    v -> go.accept(() -> enqueueMedia(b, pageUrl))));
            card.addView(Ui.divider(this));
        }
        if (audio != null) {
            final MediaSniff.Item a = audio;
            card.addView(Ui.menuRow(this, R.drawable.ic_bell,
                    "Chỉ âm thanh", a.qualityLabel()
                            + MediaSniff.watermarkLabel(a),
                    v -> go.accept(() -> enqueueMedia(a, pageUrl))));
            card.addView(Ui.divider(this));
        }
        if (images.size() > 1) {
            card.addView(Ui.menuRow(this, R.drawable.ic_image,
                    "Tải tất cả ảnh (" + images.size() + ")",
                    "Xếp hàng nền, thông báo im lặng",
                    v -> go.accept(() -> {
                        for (MediaSniff.Item img : images) {
                            enqueueMedia(img, pageUrl);
                        }
                        Toast.makeText(this, "Đã xếp " + images.size()
                                + " ảnh vào hàng đợi",
                                Toast.LENGTH_SHORT).show();
                    })));
            card.addView(Ui.divider(this));
        }
        if (sorted.isEmpty()) {
            card.addView(Ui.menuRow(this, R.drawable.ic_info,
                    "Chưa thấy media trên trang này",
                    "Mở video rồi thử lại — bộ ngửi chạy thụ động",
                    v -> {}));
        } else {
            for (MediaSniff.Item it : sorted) {
                final MediaSniff.Item item = it;
                card.addView(Ui.menuRow(this,
                        it.kind == MediaSniff.Kind.IMAGE
                                ? R.drawable.ic_image
                                : it.kind == MediaSniff.Kind.AUDIO
                                ? R.drawable.ic_bell
                                : R.drawable.ic_play,
                        it.qualityLabel() + " · " + it.kind,
                        (it.label == null ? "" : it.label)
                                + MediaSniff.watermarkLabel(it),
                        v -> go.accept(() ->
                                enqueueMedia(item, pageUrl))));
                card.addView(Ui.divider(this));
            }
        }
        content.addView(card);
        content.addView(Ui.groupTitle(this, R.drawable.ic_layers,
                "Hàng loạt / hàng đợi"));
        LinearLayout batch = Ui.card(this);
        batch.addView(Ui.menuRow(this, R.drawable.ic_users,
                "Tải hàng loạt kênh/profile",
                "Trang kênh công khai · chọn tất cả/khoảng/số lượng",
                v -> go.accept(() -> channelBatchDialog(pageUrl))));
        batch.addView(Ui.divider(this));
        batch.addView(Ui.menuRow(this, R.drawable.ic_list,
                "Quản lý hàng đợi tải",
                "Tạm dừng · tiếp tục · huỷ · thử lại · tốc độ/ETA",
                v -> go.accept(this::queueDialog)));
        content.addView(batch);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        holder[0] = Ui.sheet(this, R.drawable.ic_download, "Tải media",
                null, scroll, java.util.Collections.singletonList(
                        new Ui.Action(R.drawable.ic_x, "Đóng",
                                false, false, null)));
    }

    private void enqueueMedia(MediaSniff.Item it, String pageUrl) {
        String ext = it.kind == MediaSniff.Kind.HLS ? ".ts"
                : it.kind == MediaSniff.Kind.AUDIO ? ".m4a"
                : it.kind == MediaSniff.Kind.IMAGE ? ".jpg" : ".mp4";
        String base = it.label == null || it.label.trim().isEmpty()
                ? "media-" + it.qualityLabel() : it.label.trim();
        if (base.length() > 60) base = base.substring(0, 60);
        String name = base.replaceAll("[\\\\/:*?\"<>|]", " ") + ext;
        String id = MediaDownload.enqueue(this, slot(), it.url,
                name, "", currentUa(),
                pageUrl == null ? "" : pageUrl, "");
        Toast.makeText(this, id == null
                ? "Link này không tải được trong bản này"
                : "Đã xếp vào hàng đợi nền · xem ở thanh thông báo",
                Toast.LENGTH_SHORT).show();
    }

    private void queueDialog() {
        List<MediaSniff.QueueItem> queue = MediaDownload.queue(this);
        if (queue.isEmpty()) {
            Toast.makeText(this, "Hàng đợi tải đang trống",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[queue.size()];
        int[] icons = new int[queue.size()];
        long now = System.currentTimeMillis();
        for (int i = 0; i < queue.size(); i++) {
            MediaSniff.QueueItem q = queue.get(i);
            String speed = MediaSniff.humanSpeed(q.speedBps(now));
            String eta = MediaSniff.humanEta(q.etaSeconds(now));
            labels[i] = q.name + " · " + q.state
                    + (q.percent() >= 0 ? " " + q.percent() + "%" : "")
                    + (speed.isEmpty() ? "" : " · " + speed)
                    + (eta.isEmpty() ? "" : " · còn " + eta)
                    + (q.error == null || q.error.isEmpty()
                            ? "" : " · " + q.error);
            icons[i] = R.drawable.ic_download;
        }
        Ui.choiceSheet(this, R.drawable.ic_list, "Hàng đợi tải",
                labels, icons, -1, which -> {
                    MediaSniff.QueueItem q = queue.get(which);
                    String[] acts = {"Tạm dừng", "Tiếp tục", "Huỷ",
                            "Thử lại"};
                    int[] actIcons = {R.drawable.ic_pause,
                            R.drawable.ic_play, R.drawable.ic_x,
                            R.drawable.ic_refresh};
                    Ui.choiceSheet(this, R.drawable.ic_download,
                            q.name, acts, actIcons, -1, act -> {
                                boolean ok = act == 0
                                        ? MediaDownload.pause(q.id)
                                        : act == 1 ? MediaDownload
                                                .resume(this, q.id)
                                        : act == 2 ? MediaDownload
                                                .cancel(q.id)
                                        : MediaDownload.retry(this, q.id);
                                Toast.makeText(this, ok ? "Đã áp dụng"
                                        : "Trạng thái hiện tại không "
                                                + "cho phép thao tác này",
                                        Toast.LENGTH_SHORT).show();
                            });
                });
    }

    private void channelBatchDialog(String pageUrl) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText urlIn = dialogInput(
                "Link kênh/profile công khai (TikTok…)",
                pageUrl == null ? "" : pageUrl);
        final EditText rangeIn = dialogInput(
                "Khoảng: trống=tất cả, ví dụ 1-20 hoặc số lượng 10",
                "");
        box.addView(urlIn);
        box.addView(rangeIn);
        TextView note = Ui.label(this,
                "Chỉ nội dung công khai. Tự dừng khi gặp 429/tường "
                        + "đăng nhập; bỏ qua video đã tải; mỗi kênh "
                        + "một thư mục; chất lượng cao nhất mỗi video.",
                Ui.SECONDARY_SP, Ui.muted(this), false);
        note.setEllipsize(null);
        box.addView(note);
        final android.app.AlertDialog[] holder =
                new android.app.AlertDialog[1];
        holder[0] = Ui.sheet(this, R.drawable.ic_users,
                "Tải hàng loạt kênh", null, box,
                java.util.Arrays.asList(Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_download,
                                "Thu thập + xếp hàng", () -> {
                                    holder[0].dismiss();
                                    startChannelBatch(
                                            urlIn.getText().toString()
                                                    .trim(),
                                            rangeIn.getText().toString()
                                                    .trim());
                                })));
    }

    private void startChannelBatch(String channelUrl, String range) {
        if (MediaSniff.isYoutubeUrl(channelUrl)) {
            Toast.makeText(this, "Tải kênh YouTube chưa có trong "
                    + "bản này (đã ghi nhận)",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (!channelUrl.startsWith("http")) {
            Toast.makeText(this, "Chưa có link kênh hợp lệ",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "Đang thu thập danh sách video công khai…",
                Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                java.net.HttpURLConnection c =
                        (java.net.HttpURLConnection) new java.net.URL(
                                channelUrl).openConnection();
                c.setConnectTimeout(20000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", currentUa());
                try {
                    String cookie = CookieManager.getInstance()
                            .getCookie(channelUrl);
                    if (cookie != null) {
                        c.setRequestProperty("Cookie", cookie);
                    }
                } catch (Exception ignored) {}
                int status = c.getResponseCode();
                String stop = MediaSniff.stopReason(status, "");
                if (!stop.isEmpty()) {
                    final String msg0 = stop;
                    runOnUiThread(() -> Toast.makeText(this, msg0,
                            Toast.LENGTH_LONG).show());
                    return;
                }
                String html;
                try (java.io.InputStream in = c.getInputStream()) {
                    html = new String(in.readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8);
                }
                stop = MediaSniff.stopReason(status, html);
                if (!stop.isEmpty()) {
                    final String msg = stop;
                    runOnUiThread(() -> Toast.makeText(this, msg,
                            Toast.LENGTH_LONG).show());
                    return;
                }
                List<MediaSniff.ChannelItem> all =
                        MediaSniff.collectChannelItems(html, channelUrl);
                int from = 1, to = 0, count = 0;
                if (range.matches("\\d+-\\d+")) {
                    String[] parts = range.split("-");
                    from = Integer.parseInt(parts[0]);
                    to = Integer.parseInt(parts[1]);
                } else if (range.matches("\\d+")) {
                    count = Integer.parseInt(range);
                }
                List<MediaSniff.ChannelItem> selected =
                        MediaSniff.select(all, from, to, count);
                String folder = MediaSniff.channelFolder("",
                        channelUrl);
                runOnUiThread(() -> {
                    if (selected.isEmpty()) {
                        Toast.makeText(this,
                                "Không thấy video công khai nào trên "
                                        + "trang kênh này",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    Toast.makeText(this, "Thấy " + all.size()
                            + " video · xếp " + selected.size()
                            + " vào thư mục " + folder,
                            Toast.LENGTH_LONG).show();
                    MediaDownload.runChannelBatch(this, slot(),
                            selected, folder, currentUa(),
                            new MediaDownload.BatchListener() {
                                @Override public void onProgress(
                                        String m) {
                                    runOnUiThread(() ->
                                            showStatusChip(m, 2500));
                                }
                                @Override public void onDone(String m) {
                                    runOnUiThread(() ->
                                            Toast.makeText(
                                                    AccountActivity.this,
                                                    m, Toast.LENGTH_LONG)
                                                    .show());
                                }
                            });
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        "Chưa thu thập được kênh: " + e.getMessage(),
                        Toast.LENGTH_LONG).show());
            }
        }, "museleha-channel-collect").start();
    }

    private void burnDialog() {
        String[] labels = {
                "Xoá bộ nhớ đệm (giữ đăng nhập)",
                "Xoá lịch sử/thẻ (giữ đăng nhập)",
                "Xoá cookie/dữ liệu trang (đăng nhập lại)",
                "Xoá tất cả của tài khoản này"};
        int[] icons = {R.drawable.ic_trash, R.drawable.ic_list,
                R.drawable.ic_key, R.drawable.ic_alert};
        Ui.choiceSheet(this, R.drawable.ic_trash,
                "Xoá dữ liệu (Burn)", labels, icons, -1, which -> {
                    int scopes = which == 0 ? Burn.CACHE
                            : which == 1 ? Burn.HISTORY
                            : which == 2 ? Burn.COOKIES
                            : Burn.CACHE | Burn.HISTORY | Burn.COOKIES;
                    new android.app.AlertDialog.Builder(this)
                            .setTitle("Xoá thật?")
                            .setMessage("Chỉ tài khoản này bị xoá. "
                                    + ((scopes & Burn.COOKIES) != 0
                                            ? "Cookie bị xoá nên sẽ "
                                                    + "phải đăng nhập lại."
                                            : "Đăng nhập được giữ."))
                            .setPositiveButton("Xoá", (d, w) -> {
                                List<WebView> views =
                                        new ArrayList<>(
                                                tabViews.values());
                                Burn.burn(this, slot(), scopes, views,
                                        summary -> runOnUiThread(() -> {
                                            Toast.makeText(this,
                                                    "Burn: " + summary,
                                                    Toast.LENGTH_LONG)
                                                    .show();
                                            if ((scopes & Burn.HISTORY)
                                                    != 0) {
                                                tabState = Store
                                                        .loadTabs(this,
                                                                slot());
                                                rebuildTabStrip();
                                            }
                                        }));
                            })
                            .setNegativeButton("Huỷ", null)
                            .show();
                });
    }

    /**
     * Menu: compact one-page grid (see showMenu), frequent first:
     * Thường dùng -> Tài khoản & chia sẻ -> Trang & tự động ->
     * Dữ liệu & hệ thống (Đóng tất cả last). Icon + short label,
     * Inter, no duplicates, no function removed. Tải lại stays
     * only on the top bar; Quay lại is system back.
     */
    private void showMenu() {
        // 1.9.7 one design system: menu uses the same tokens as
        // every screen (no compact scale). 2-column grid, cells at
        // least 52dp, scrolls when there are many items instead of
        // shrinking text below the shared scale.
        buildMenuSheet();
    }

    private void buildMenuSheet() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        final android.app.AlertDialog[] holder =
                new android.app.AlertDialog[1];
        java.util.function.Consumer<Runnable> go = action -> {
            if (holder[0] != null) holder[0].dismiss();
            action.run();
        };
        Store.Account curAcc = Store.loadAccount(this, slot());
        Store.State tokState = Store.loadState(this, slot());

        // 1) Thường dùng — daily actions first.
        content.addView(Ui.groupTitle(this, R.drawable.ic_zap, "Thường dùng"));
        LinearLayout frequent = menuCard();
        frequent.addView(Ui.menuRow(this, R.drawable.ic_users,
                "Đội Muse phối hợp", "Làm · Kiểm chéo · Chốt",
                v -> go.accept(this::openTeam)));
        frequent.addView(Ui.divider(this));
        frequent.addView(Ui.menuRow(this, R.drawable.ic_calendar,
                "Lịch gửi việc", null, v -> go.accept(() -> showPanel(1))));
        frequent.addView(Ui.divider(this));
        // Badge rule: supplementary only when it exists, FIRST;
        // otherwise weekly alone. Never a "--" placeholder.
        String tokSub = (TokenUsage.hasAdditional(
                        tokState.tokenAdditionalPercent,
                        tokState.tokenAdditionalUnlimited)
                        ? "Bổ sung " + TokenUsage.additionalLabel(
                                tokState.tokenAdditionalPercent,
                                tokState.tokenAdditionalUnlimited) + " · "
                        : "")
                + (tokState.tokenPercent >= 0
                        ? "Tuần " + TokenUsage.label(tokState.tokenPercent)
                        : "Chưa đọc được")
                + (tokenDiag.isEmpty() ? "" : " · " + tokenDiag);
        frequent.addView(Ui.menuRow(this, R.drawable.ic_battery,
                "Token", tokSub,
                v -> go.accept(this::refreshTokenUsage)));
        frequent.addView(Ui.divider(this));
        frequent.addView(Ui.menuRow(this, R.drawable.ic_download, "Tải về",
                null, v -> go.accept(() -> showPanel(2))));
        frequent.addView(Ui.divider(this));
        frequent.addView(Ui.menuRow(this, R.drawable.ic_user_plus,
                "Thêm tài khoản",
                "Tối đa " + Store.SLOTS + " tài khoản",
                v -> go.accept(this::addAccountDialog)));
        frequent.addView(Ui.divider(this));
        frequent.addView(Ui.menuRow(this, R.drawable.ic_list, "Nhật ký",
                null, v -> go.accept(() -> showPanel(3))));
        content.addView(frequent);

        // 2) Tài khoản & chia sẻ — share labels say where it goes /
        //    where it comes from, no guessing.
        content.addView(Ui.groupTitle(this, R.drawable.ic_user,
                "Tài khoản & chia sẻ"));
        LinearLayout accounts = menuCard();
        accounts.addView(Ui.menuRow(this, R.drawable.ic_users,
                "Quản lý tài khoản", "Đổi tên · xoá tài khoản",
                v -> go.accept(this::manageAccountsDialog)));
        accounts.addView(Ui.divider(this));
        accounts.addView(Ui.menuRow(this, R.drawable.ic_search,
                "Tìm tài khoản", null, v -> go.accept(this::searchDialog)));
        accounts.addView(Ui.divider(this));
        accounts.addView(Ui.menuRow(this, R.drawable.ic_settings,
                "Cài đặt tài khoản", null, v -> go.accept(() -> showPanel(4))));
        accounts.addView(Ui.divider(this));
        accounts.addView(Ui.menuRow(this, R.drawable.ic_check_circle,
                "Trạng thái các Muse", "Đăng nhập · chạy nền",
                v -> go.accept(this::healthDialog)));
        accounts.addView(Ui.divider(this));
        accounts.addView(Ui.menuRow(this, R.drawable.ic_send,
                "Gửi trang cho Muse khác",
                "Trang đang mở → Muse khác",
                v -> go.accept(this::shareToOther)));
        accounts.addView(Ui.divider(this));
        boolean sharedWaiting =
                !Store.settingString(this, "sharedClip", "").isEmpty();
        accounts.addView(Ui.menuRow(this, R.drawable.ic_restore,
                sharedWaiting
                        ? "Nhận trang từ Muse khác (có mới)"
                        : "Nhận trang từ Muse khác",
                sharedWaiting ? "Có nội dung chờ nhận" : "Chưa có gì",
                v -> go.accept(this::receiveShared)));
        content.addView(accounts);

        // 3) Trang & tự động — page actions, then automation toggles.
        content.addView(Ui.groupTitle(this, R.drawable.ic_globe,
                "Trang & tự động"));
        LinearLayout trang = menuCard();
        trang.addView(Ui.menuRow(this, R.drawable.ic_home, "Trang chủ",
                null, v -> go.accept(
                        () -> loadUrlWithSandboxHeaders(webView,
                                Store.appHome(curAcc.app)))));
        trang.addView(Ui.divider(this));
        trang.addView(Ui.menuRow(this, R.drawable.ic_copy, "Sao chép liên kết",
                null, v -> go.accept(() -> {
                    ClipboardManager cm = (ClipboardManager)
                            getSystemService(CLIPBOARD_SERVICE);
                    String url = webView.getUrl();
                    cm.setPrimaryClip(ClipData.newPlainText("MuseLEHA",
                            url == null ? "" : url));
                    Toast.makeText(this, "Đã sao chép liên kết",
                            Toast.LENGTH_SHORT).show();
                })));
        trang.addView(Ui.divider(this));
        trang.addView(Ui.menuRow(this, R.drawable.ic_external,
                "Mở bằng trình duyệt", null, v -> go.accept(() -> {
                    String url = webView.getUrl();
                    if (url != null) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW,
                                    Uri.parse(url)));
                        } catch (Exception e) {
                            Toast.makeText(this, "Không mở được trình duyệt",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                })));
        trang.addView(Ui.divider(this));
        trang.addView(Ui.menuRow(this, R.drawable.ic_window,
                "Cửa sổ riêng", null,
                v -> go.accept(this::separateWindowDialog)));
        trang.addView(Ui.divider(this));
        trang.addView(Ui.menuRow(this, R.drawable.ic_pip,
                "Cửa sổ nổi (PiP)", null, v -> go.accept(this::enterPip)));
        trang.addView(Ui.divider(this));
        trang.addView(Ui.row(this, R.drawable.ic_eye,
                "Tự nổi khi rời app", null,
                Ui.toggle(this, Store.settingBool(this, "pipAuto", false),
                        v -> Store.putSetting(this, "pipAuto", v)), null));
        trang.addView(Ui.divider(this));
        trang.addView(approveToggleRow(curAcc, null));
        trang.addView(Ui.divider(this));
        trang.addView(Ui.row(this, R.drawable.ic_send, "Enter = Gửi",
                Store.enterToSend(this)
                        ? "Shift+Enter = xuống hàng"
                        : "Enter = xuống hàng · Shift+Enter = gửi",
                Ui.toggle(this, Store.enterToSend(this), v -> {
                    Store.putSetting(this, "enterToSend", v);
                    if (webView != null && bridge != null) {
                        AutoEngine.attachAndInject(webView, bridge, slot());
                    }
                }), null));
        trang.addView(Ui.divider(this));
        trang.addView(Ui.row(this, R.drawable.ic_download, "Tự tải file",
                curAcc.autoDownload ? "Đang bật" : "Đang tắt",
                Ui.toggle(this, curAcc.autoDownload, v -> {
                    curAcc.autoDownload = v;
                    Store.saveAccount(this, curAcc);
                }), null));
        trang.addView(Ui.divider(this));
        trang.addView(Ui.row(this, R.drawable.ic_bell,
                "Tóm tắt thông báo",
                Store.settingBool(this, "smartSummary", false)
                        ? "Đang bật" : "Đang tắt",
                Ui.toggle(this,
                        Store.settingBool(this, "smartSummary", false),
                        v -> Store.putSetting(this, "smartSummary", v)),
                null));
        content.addView(trang);

        // 3b) Công cụ trang — reader/print/translate + per-account
        //     page toggles (dark/no-images/unlock copy).
        content.addView(Ui.groupTitle(this, R.drawable.ic_list,
                "Công cụ trang"));
        LinearLayout tools = menuCard();
        tools.addView(Ui.menuRow(this, R.drawable.ic_list, "Đọc gọn",
                null, v -> go.accept(this::readerMode)));
        tools.addView(Ui.divider(this));
        tools.addView(Ui.menuRow(this, R.drawable.ic_file, "In / lưu PDF",
                null, v -> go.accept(this::printPage)));
        tools.addView(Ui.divider(this));
        tools.addView(Ui.menuRow(this, R.drawable.ic_globe, "Dịch trang",
                null, v -> go.accept(this::translatePage)));
        tools.addView(Ui.divider(this));
        tools.addView(Ui.row(this, R.drawable.ic_moon, "Trang tối",
                curAcc.darkPages ? "Đang bật" : "Đang tắt",
                Ui.toggle(this, curAcc.darkPages,
                        v -> toggleDarkPages(v)), null));
        tools.addView(Ui.divider(this));
        tools.addView(Ui.row(this, R.drawable.ic_image, "Tắt ảnh",
                curAcc.noImages ? "Đang bật" : "Đang tắt",
                Ui.toggle(this, curAcc.noImages,
                        v -> toggleNoImages(v)), null));
        tools.addView(Ui.divider(this));
        tools.addView(Ui.row(this, R.drawable.ic_copy, "Mở khoá sao chép",
                curAcc.unlockCopy ? "Đang bật" : "Đang tắt",
                Ui.toggle(this, curAcc.unlockCopy,
                        v -> toggleUnlockCopy(v)), null));
        tools.addView(Ui.divider(this));
        tools.addView(Ui.menuRow(this, R.drawable.ic_edit,
                "Chỉnh sửa trang",
                "Sửa chữ/màu/sticker · chỉ trên máy bạn",
                v -> go.accept(this::openPageEditor)));
        tools.addView(Ui.divider(this));
        tools.addView(Ui.menuRow(this, R.drawable.ic_download,
                "Tải media",
                "Video/âm thanh/ảnh · nét nhất · hàng đợi nền",
                v -> go.accept(this::openMediaSheet)));
        tools.addView(Ui.divider(this));
        tools.addView(Ui.menuRow(this, R.drawable.ic_eye,
                "Thẻ ẩn danh mới", "Đóng thẻ là xoá dữ liệu thẻ",
                v -> go.accept(() -> newIncognitoTab(Store.HOME_URL))));
        content.addView(tools);

        // 4) Dữ liệu & hệ thống — backup/restore, settings, danger last.
        content.addView(Ui.groupTitle(this, R.drawable.ic_folder,
                "Dữ liệu & hệ thống"));
        LinearLayout system = menuCard();
        system.addView(Ui.menuRow(this, R.drawable.ic_save, "Sao lưu",
                null, v -> go.accept(() -> openMain("backup", slot()))));
        system.addView(Ui.divider(this));
        system.addView(Ui.menuRow(this, R.drawable.ic_restore, "Khôi phục",
                null, v -> go.accept(() -> openMain("restore", slot()))));
        system.addView(Ui.divider(this));
        system.addView(Ui.menuRow(this, R.drawable.ic_trash,
                "Xoá dữ liệu (Burn)",
                "Cookie / bộ nhớ đệm / lịch sử của tài khoản này",
                v -> go.accept(this::burnDialog)));
        system.addView(Ui.divider(this));
        system.addView(Ui.menuRow(this, R.drawable.ic_settings,
                "Cài đặt chung", null,
                v -> go.accept(() -> openMain("settings", slot()))));
        system.addView(Ui.divider(this));
        system.addView(Ui.row(this, Ui.night(this) ? R.drawable.ic_moon
                        : R.drawable.ic_sun,
                "Giao diện tối", Ui.night(this) ? "Đang bật" : "Đang tắt",
                Ui.toggle(this, Ui.night(this), v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    toggleThemeInPlace();
                }), null));
        system.addView(Ui.divider(this));
        system.addView(Ui.row(this, R.drawable.ic_zap, "Chế độ mượt",
                Store.smoothMode(this)
                        ? "Đang bật · ẩn là dừng quét trang"
                        : "Đang tắt",
                Ui.toggle(this, Store.smoothMode(this), v -> {
                    Store.setSmoothMode(this, v);
                    Toast.makeText(this, v
                            ? "Chế độ mượt: bật"
                            : "Chế độ mượt: tắt",
                            Toast.LENGTH_SHORT).show();
                }), null));
        system.addView(Ui.divider(this));
        system.addView(Ui.menuRow(this, R.drawable.ic_clock,
                "Nhật ký hiệu năng", "Thời gian mở · chuyển acc",
                v -> go.accept(this::perfLogDialog)));
        system.addView(Ui.divider(this));
        system.addView(Ui.menuRow(this, R.drawable.ic_info, "Giới thiệu",
                "1.9.15", v -> go.accept(() -> openMain("about", slot()))));
        system.addView(Ui.divider(this));
        system.addView(Ui.row(this, R.drawable.ic_power, "Đóng tất cả",
                null, Ui.valueChevron(this, null),
                v -> go.accept(() -> Store.sendCloseAll(this, false)), true));
        content.addView(system);

        menuGrid(content);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        holder[0] = Ui.sheet(this, R.drawable.ic_more, "Menu MuseLEHA",
                null, scroll, java.util.Collections.singletonList(
                        new Ui.Action(R.drawable.ic_x, "Đóng",
                                false, false, null)));
    }

    /**
     * 2-column menu grid on the shared token scale: cells at
     * the shared 44dp row token, same text/icon scale as other
     * screens; the sheet
     * scrolls when items do not fit instead of shrinking text. Chevron chips are dropped
     * (the whole cell is the button); toggle switches become a
     * small Bật/Tắt state and the whole cell toggles, which keeps
     * the label readable in a half-width cell.
     */
    private void menuGrid(LinearLayout content) {
        java.util.List<LinearLayout> cards = new java.util.ArrayList<>();
        int pairRows = 0;
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child instanceof LinearLayout
                    && child.getBackground() != null) {
                LinearLayout card = (LinearLayout) child;
                cards.add(card);
                int rows = 0;
                for (int j = 0; j < card.getChildCount(); j++) {
                    if (card.getChildAt(j) instanceof LinearLayout) rows++;
                }
                pairRows += (rows + 1) / 2;
            }
        }
        // Cells wrap their content height (min 44 single-line /
        // 52 two-line via Ui.row). A fixed 44dp height clipped the
        // secondary text bottom in 1.9.9 — never fix cell height.
        for (LinearLayout card : cards) {
            java.util.List<View> rows = new java.util.ArrayList<>();
            for (int j = 0; j < card.getChildCount(); j++) {
                View v = card.getChildAt(j);
                if (v instanceof LinearLayout) rows.add(v);
            }
            card.removeAllViews();
            card.setPadding(Ui.dp(this, 3), Ui.dp(this, 3),
                    Ui.dp(this, 3), Ui.dp(this, 3));
            for (int j = 0; j < rows.size(); j += 2) {
                LinearLayout pair = new LinearLayout(this);
                pair.setOrientation(LinearLayout.HORIZONTAL);
                for (int k = j; k < Math.min(j + 2, rows.size()); k++) {
                    LinearLayout row = (LinearLayout) rows.get(k);
                    menuCell(row);
                    LinearLayout.LayoutParams lp =
                            new LinearLayout.LayoutParams(0,
                                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    lp.setMargins(Ui.dp(this, 2), Ui.dp(this, 2),
                            Ui.dp(this, 2), Ui.dp(this, 2));
                    pair.addView(row, lp);
                }
                if (rows.size() % 2 == 1 && j == rows.size() - 1) {
                    // Keep the last odd cell half-width, not stretched.
                    View spacer = new View(this);
                    pair.addView(spacer, new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                }
                card.addView(pair);
            }
        }
    }

    /** One compact menu cell: drop chevron, toggle -> Bật/Tắt state. */
    private void menuCell(LinearLayout row) {
        // Keep Ui.row min height (44/52); tighter horizontal padding
        // gives the label more width in a half-width cell.
        row.setPadding(Ui.dp(this, 8), Ui.dp(this, 6),
                Ui.dp(this, 8), Ui.dp(this, 6));
        if (row.getChildCount() < 3) return;
        View trailing = row.getChildAt(row.getChildCount() - 1);
        if (trailing instanceof android.widget.Switch) {
            final android.widget.Switch sw =
                    (android.widget.Switch) trailing;
            sw.setVisibility(View.GONE);
            final TextView state = Ui.label(this,
                    sw.isChecked() ? "Bật" : "Tắt", 11f,
                    sw.isChecked() ? Ui.accent(this) : Ui.muted(this),
                    true);
            state.setSingleLine(true);
            row.addView(state);
            row.setClickable(true);
            row.setFocusable(true);
            row.setBackground(Ui.boundedRipple(this, Ui.surface(this), 13));
            row.setOnClickListener(v -> {
                sw.setChecked(!sw.isChecked());
                state.setText(sw.isChecked() ? "Bật" : "Tắt");
                state.setTextColor(sw.isChecked()
                        ? Ui.accent(this) : Ui.muted(this));
            });
        } else {
            // Chevron/value chip: the cell itself is the button.
            trailing.setVisibility(View.GONE);
        }
    }

    private void perfLogDialog() {
        java.util.List<String> lines = Perf.recent(getFilesDir(), 30);
        String body = lines.isEmpty()
                ? "Chưa có dữ liệu. Thoát ra vào lại app vài lần rồi xem lại."
                : String.join("\n", lines);
        TextView tv = Ui.label(this, body, 12, Ui.muted(this), false);
        tv.setPadding(Ui.dp(this, 4), Ui.dp(this, 4),
                Ui.dp(this, 4), Ui.dp(this, 4));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(tv);
        Ui.sheet(this, R.drawable.ic_list, "Nhật ký hiệu năng",
                "Giữ nóng tối đa " + Perf.effectiveWarmLimit(
                        Store.warmLimit(this), Store.smoothMode(this))
                        + " acc · Chế độ mượt "
                        + (Store.smoothMode(this) ? "bật" : "tắt"),
                scroll, java.util.Collections.singletonList(
                        new Ui.Action(R.drawable.ic_x, "Đóng",
                                false, false, null)));
    }

    /** Menu group card inside the sheet (no side margins/elevation). */
    private LinearLayout menuCard() {
        LinearLayout card = Ui.card(this);
        card.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.setElevation(0);
        card.setBackground(Ui.rounded(Ui.surfaceMuted(this),
                Ui.dp(this, Ui.RADIUS_CARD)));
        return card;
    }

    private void registerCloseReceiver() {
        closeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (Store.ACTION_CLOSE_ALL.equals(intent.getAction())) {
                    closeSelf(intent.getBooleanExtra(Store.EXTRA_FORCE, false));
                } else if (Store.ACTION_CLOSE_SLOT.equals(intent.getAction())
                        && intent.getIntExtra(Store.EXTRA_SLOT, -1) == slot()) {
                    closeSelf(false);
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Store.ACTION_CLOSE_SLOT);
        filter.addAction(Store.ACTION_CLOSE_ALL);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(closeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(closeReceiver, filter);
        }
    }

    /**
     * Flush cookies and remove the task. Kill the process too, unless
     * keep-alive is on for this account and this is not a forced close
     * (backup/restore/delete), in which case the background service in this
     * process keeps the account connected.
     */
    private void closeSelf(boolean force) {
        if (closing) return;
        closing = true;
        try {
            if (webView != null) {
                saveStateGuarded(webView.getUrl(), webView.getTitle());
            }
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {
        }
        Store.removeFromOpenOrder(this, slot());
        finishAndRemoveTask();
        Store.Account account = Store.loadAccount(this, slot());
        if (!force && account.keepAlive) {
            Scheduler.startKeepAlive(this, slot());
            return;
        }
        // Give the system a moment to tear down, then end the process so the
        // profile files are fully released (needed for backup/delete).
        new Thread(() -> {
            try { Thread.sleep(250); } catch (InterruptedException ignored) {}
            Process.killProcess(Process.myPid());
        }).start();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null && !activeIncognito()) {
            try { webView.saveState(outState); } catch (Exception ignored) {}
        }
        if (!activeIncognito()) snapshotDraft();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        // Warm task brought to front: keep the live page exactly as left.
        super.onNewIntent(intent);
        setIntent(intent);
        handleRetryDownloadIntent(intent);
    }

    @Override
    protected void onResume() {
        long t0 = System.currentTimeMillis();
        super.onResume();
        AppLock.check(this, null);
        // No reload ever on return/switch: the warm WebView shows the
        // page exactly as left; we only unpause its timers/scanning.
        if (webView != null) {
            try { webView.onResume(); } catch (Exception ignored) {}
            AutoEngine.setPageActive(webView, true);
            refreshSandboxIfChanged();
            refreshPageScriptsIfConfigChanged();
        }
        // Rebuild the strip only when account data actually changed.
        long key = Store.accountsMtime(this) * 31 + slot()
                + (compactWindow ? 1 : 0)
                + Store.tokenStateKey(this);
        if (key != stripKey) rebuildStrip();
        adaptWindow();
        // Panel already built stays as-is; do not rebuild on every resume.
        long now = System.currentTimeMillis();
        if (now - lastResumeWriteAt > 30000) {
            lastResumeWriteAt = now;
            final int slot = slot();
            new Thread(() -> {
                Store.setLastSlot(AccountActivity.this, slot);
                Store.saveState(AccountActivity.this, slot, null, null,
                        System.currentTimeMillis());
            }, "museleha-state").start();
        }
        updateBackState();
        // Open/switch to this account: refresh its token % in the
        // background (cached <5min is kept, no reload/navigation).
        tokenResumed = true;
        scheduleTokenScan(0);
        Perf.log(getFilesDir(), "resume acc" + slot(),
                System.currentTimeMillis() - t0);
    }

    @Override
    protected void onPause() {
        // Pause this page's JS timers + automation scanning while hidden
        // (smooth mode). The page itself, scroll and draft stay intact;
        // onResume unpauses without any reload. Previously every warm
        // account kept scanning its DOM in the background: main lag cause.
        try {
            if (webView != null) {
                AutoEngine.setPageActive(webView, false);
                if (Store.smoothMode(this) && !inPip) {
                    try { webView.onPause(); } catch (Exception ignored) {}
                }
                saveStateGuarded(webView.getUrl(), webView.getTitle());
                syncActiveTabFromView();
                persistTabs();
                if (!activeIncognito()) snapshotDraft();
            }
            long nowMs = System.currentTimeMillis();
            if (nowMs - lastCookieFlushAt > 30000) {
                lastCookieFlushAt = nowMs;
                CookieManager.getInstance().flush();
            }
        } catch (Exception ignored) {
        }
        flushBlocked();
        tokenResumed = false;
        if (webView != null) webView.removeCallbacks(tokenRunnable);
        AppLock.onPaused();
        super.onPause();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // Release WebView cache under memory pressure instead of
        // letting the system kill warm account processes.
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL && webView != null) {
            try { webView.clearCache(false); } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onDestroy() {
        if (closeReceiver != null) {
            try { unregisterReceiver(closeReceiver); } catch (Exception ignored) {}
            closeReceiver = null;
        }
        syncActiveTabFromView();
        persistTabs();
        for (WebView v : tabViews.values()) {
            ViewGroup parent = (ViewGroup) v.getParent();
            if (parent != null) parent.removeView(v);
            try { v.stopLoading(); v.destroy(); }
            catch (Exception ignored) {}
        }
        tabViews.clear();
        webView = null;
        super.onDestroy();
    }

    /** Instant back: popup -> panel -> WebView history -> warm task to
     *  back. The page/draft/scroll stay alive; no reload, no finish. */
    private void goBackInstant() {
        if (popupView != null) {
            if (popupView.canGoBack()) popupView.goBack();
            else closePopup();
        } else if (panelIndex != 0) {
            showPanel(0);
        } else if (webView != null && webView.canGoBack()) {
            snapshotDraft();
            webView.goBack();
        } else {
            moveTaskToBack(true);
        }
        updateBackState();
    }

    private void updateBackState() {
        // No top-bar Quay lại button since 1.9.5 (space for the
        // account strip); system/gesture back -> goBackInstant.
    }

    @Override
    public void onBackPressed() {
        goBackInstant();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE_CHOOSER && fileCallback != null) {
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    ClipData clip = data.getClipData();
                    results = new Uri[clip.getItemCount()];
                    for (int i = 0; i < clip.getItemCount(); i++) {
                        results[i] = clip.getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    results = new Uri[]{data.getData()};
                }
            }
            fileCallback.onReceiveValue(results);
            fileCallback = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_WEB_PERMISSIONS && pendingPermission != null) {
            boolean allGranted = grantResults.length > 0;
            for (int r : grantResults) {
                if (r != PackageManager.PERMISSION_GRANTED) allGranted = false;
            }
            if (allGranted) {
                pendingPermission.grant(pendingPermission.getResources());
            } else {
                pendingPermission.deny();
                Toast.makeText(this, "Chưa cấp quyền camera/micro",
                        Toast.LENGTH_SHORT).show();
            }
            pendingPermission = null;
            pendingAndroidPermissions = null;
        }
    }
}
