package com.leha.museleha;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.net.Uri;
import android.os.Process;
import android.view.ContextThemeWrapper;
import android.webkit.CookieManager;
import android.webkit.HttpAuthHandler;
import android.webkit.JsResult;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.ValueCallback;
import android.webkit.WebViewClient;

import java.util.HashSet;
import java.util.Set;

/**
 * Background service for one account, running in that account's own process
 * (:accNN). Two jobs:
 *  - keep-alive: hold the account page open so auto-download / auto-approve
 *    keep working while the app is closed;
 *  - run a scheduled job: load Muse, fill the composer, send, verify, log.
 *
 * The service WebView shares the process (and therefore the Chromium
 * profile) with the account activity when both are alive; that is the safe
 * way to share a profile — two processes on one profile would corrupt it.
 * Native dedupe prevents double download/approve/send.
 */
public abstract class AccountService extends Service {
    protected abstract int slot();

    public static final String ACTION_KEEP_ALIVE = "com.leha.museleha.KEEP_ALIVE";
    public static final String ACTION_STOP_KEEP_ALIVE = "com.leha.museleha.STOP_KEEP_ALIVE";
    public static final String ACTION_RUN_JOB = "com.leha.museleha.RUN_JOB";
    public static final String ACTION_RUN_TEAM_STEP = "com.leha.museleha.RUN_TEAM_STEP";

    private WebView webView;
    private AutoEngine.Bridge bridge;
    // 1.9.12 sandbox for this slot (same process as the account
    // activity, so the same identity/proxy must apply here too).
    private volatile Sandbox.Config sandboxCfg;
    private String originalUa;
    private final java.util.concurrent.atomic.AtomicInteger blockedPending =
            new java.util.concurrent.atomic.AtomicInteger();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> runningOccurrences = new HashSet<>();
    private boolean keepAliveActive;
    private boolean jobRunning;
    // Set only while a scheduled/manual job run is attaching files; the
    // file chooser then auto-returns these instead of showing UI.
    private volatile Uri[] automationAttachUris;
    private volatile boolean attachDelivered;
    private String attachFailedNames = "";
    private PowerManager.WakeLock wakeLock;
    private BroadcastReceiver closeReceiver;
    // Team-step run state (one at a time, guarded by runningOccurrences).
    private boolean teamSendVerified;
    private String teamLastCaptured = "";
    private long teamMarkerSeenAt;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        try {
            WebView.setDataDirectorySuffix(Store.suffix(slot()));
        } catch (IllegalStateException ignored) {
            // Activity in this process already created a WebView with the
            // same suffix; sharing the profile is intended.
        }
        super.onCreate();
        registerCloseReceiver();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        Store.Account account = Store.loadAccount(this, slot());
        if (!ACTION_STOP_KEEP_ALIVE.equals(action)) {
            refreshSandbox(account);
        }
        if (ACTION_STOP_KEEP_ALIVE.equals(action)) {
            keepAliveActive = false;
            if (!jobRunning) {
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        if (ACTION_RUN_JOB.equals(action)) {
            long jobId = intent.getLongExtra(Scheduler.EXTRA_JOB_ID, -1);
            long scheduled = intent.getLongExtra(Scheduler.EXTRA_SCHEDULED_TIME, 0);
            boolean late = intent.getBooleanExtra(Scheduler.EXTRA_LATE, false);
            boolean manual = intent.getBooleanExtra(Scheduler.EXTRA_MANUAL, false);
            startForegroundCompat(5000 + slot(),
                    Notify.jobRunningNotification(this, slot(), account.displayName()));
            runJob(jobId, scheduled, late, manual);
            return START_STICKY;
        }
        if (ACTION_RUN_TEAM_STEP.equals(action)) {
            long workflowId = intent.getLongExtra(TeamStore.EXTRA_TEAM_ID, -1);
            String stepKey = intent.getStringExtra(TeamStore.EXTRA_TEAM_STEP_KEY);
            runTeamStep(workflowId, stepKey == null ? "" : stepKey, account);
            return START_STICKY;
        }
        // Default: keep-alive.
        keepAliveActive = true;
        startForegroundCompat(5000 + slot(),
                Notify.keepAliveNotification(this, slot(), account.displayName()));
        ensureWebView();
        if (webView.getUrl() == null) {
            Store.State state = Store.loadState(this, slot());
            String url = state.lastUrl != null && state.lastUrl.startsWith("http")
                    && !Store.isRemovedAppUrl(state.lastUrl)
                    ? state.lastUrl : Store.homeUrlForSlot(this, slot());
            Sandbox.Config cfg = sandboxCfg;
            String[][] headers = cfg == null ? new String[0][]
                    : Sandbox.doNotTrackHeaders(cfg.doNotTrack);
            if (headers.length == 0) {
                webView.loadUrl(url);
            } else {
                java.util.Map<String, String> map =
                        new java.util.HashMap<>();
                for (String[] h : headers) map.put(h[0], h[1]);
                webView.loadUrl(url, map);
            }
        }
        return START_STICKY;
    }

    private void startForegroundCompat(int id, android.app.Notification notification) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else if (Build.VERSION.SDK_INT >= 29) {
                startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(id, notification);
            }
        } catch (Exception e) {
            try {
                startForeground(id, notification);
            } catch (Exception ignored) {
            }
        }
    }

    /** Re-apply this slot's sandbox if the service WebView already
     *  exists (settings may have changed since it was created). */
    private void refreshSandbox(Store.Account account) {
        Sandbox.Config cfg = Store.effectiveSandbox(this, account);
        sandboxCfg = cfg;
        if (webView == null) return;
        try {
            WebSettings s = webView.getSettings();
            String effectiveUa = Sandbox.resolveUa(cfg.uaPreset,
                    cfg.desktopSite, originalUa);
            if (effectiveUa != null) s.setUserAgentString(effectiveUa);
            s.setBlockNetworkImage(false);
            s.setLoadsImagesAutomatically(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(
                    webView, !cfg.blockThirdPartyCookies);
            SandboxProxy.apply(cfg);
            if (bridge != null) {
                bridge.setUserAgent(s.getUserAgentString());
            }
        } catch (Exception ignored) {
        }
    }

    private void ensureWebView() {
        if (webView != null) return;
        Context themed = new ContextThemeWrapper(this, R.style.AppTheme);
        webView = new WebView(themed);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        String ua = s.getUserAgentString();
        originalUa = ua == null ? null
                : ua.replace("; wv", "").replace("Version/4.0 ", "");
        Sandbox.Config cfg = Store.effectiveSandbox(this,
                Store.loadAccount(this, slot()));
        sandboxCfg = cfg;
        String effectiveUa = Sandbox.resolveUa(cfg.uaPreset,
                cfg.desktopSite, originalUa);
        if (effectiveUa != null) s.setUserAgentString(effectiveUa);
        s.setBlockNetworkImage(false);
        s.setLoadsImagesAutomatically(true);
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView,
                !cfg.blockThirdPartyCookies);
        // Process-wide ProxyController == per-account in this
        // slot's own process (androidx.webkit vendored 1.9.13;
        // see SandboxProxy). Applied before any service load.
        SandboxProxy.apply(cfg);
        bridge = new AutoEngine.Bridge(this, slot());
        bridge.setUserAgent(s.getUserAgentString());
        webView.addJavascriptInterface(bridge, "MuseLEHA");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest request) {
                try {
                    Sandbox.Config cfg = sandboxCfg;
                    if (cfg != null && cfg.adBlock && request != null
                            && request.getUrl() != null
                            && Sandbox.isBlockedUrl(
                                    request.getUrl().toString(),
                                    request.isForMainFrame())) {
                        if (blockedPending.incrementAndGet() >= 20) {
                            Store.addBlocked(AccountService.this, slot(),
                                    blockedPending.getAndSet(0));
                        }
                        return new WebResourceResponse("text/plain",
                                "utf-8", new java.io.ByteArrayInputStream(
                                        new byte[0]));
                    }
                } catch (Exception ignored) {
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public void onReceivedHttpAuthRequest(WebView view,
                    HttpAuthHandler handler, String host, String realm) {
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
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                CookieManager.getInstance().flush();
                Sandbox.Config cfg = sandboxCfg;
                if (cfg != null && url != null
                        && url.startsWith("http")) {
                    String js = Sandbox.identityScript(cfg.uaPreset,
                            cfg.desktopSite,
                            view.getSettings().getUserAgentString())
                            + Sandbox.doNotTrackScript(cfg.doNotTrack)
                            + Sandbox.timezoneScript(cfg.timezoneId);
                    if (!js.isEmpty()) {
                        try {
                            view.evaluateJavascript(js, null);
                        } catch (Exception ignored) {
                        }
                    }
                }
                AutoEngine.attachAndInject(view, bridge, slot());
                if (url != null && url.startsWith("http")) {
                    Store.saveState(AccountService.this, slot(), url, view.getTitle(), 0);
                }
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                Uri[] uris = automationAttachUris;
                if (uris != null && uris.length > 0) {
                    attachDelivered = true;
                    callback.onReceiveValue(uris);
                    return true;
                }
                callback.onReceiveValue(null);
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                Store.Account account = Store.loadAccount(AccountService.this, slot());
                if (account.approveMode != 0) {
                    AutoLog.add(AccountService.this, slot(), "approve",
                            "Đã tự duyệt hộp thoại: " + Scheduler.snippet(message));
                    result.confirm();
                } else {
                    result.cancel();
                }
                return true;
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                result.confirm();
                return true;
            }
        });
        webView.onResume();
        webView.resumeTimers();
        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, len) -> {
            String name = Downloader.enqueue(this, slot(), url, null, mimeType, userAgent, contentDisposition);
            if (name != null) {
                AutoLog.add(this, slot(), "download", "Tải tệp (nền): " + name);
            }
        });
    }

    // ---------- scheduled job execution ----------

    private void runJob(final long jobId, final long scheduled, final boolean late,
                        final boolean manual) {
        runJob(jobId, scheduled, late, manual, 0);
    }

    private void runJob(final long jobId, final long scheduled, final boolean late,
                        final boolean manual, final int deferRetry) {
        // A Team Muse step owns this WebView right now: defer the job
        // instead of two automations fighting over one composer.
        boolean teamRunning = false;
        for (String occ : runningOccurrences) {
            if (occ.startsWith("team:")) teamRunning = true;
        }
        if (teamRunning && deferRetry < 20) {
            AutoLog.add(this, slot(), "job",
                    "Hoãn việc theo lịch 1 phút vì Đội Muse đang chạy bước phối hợp");
            handler.postDelayed(() -> runJob(jobId, scheduled, late, manual,
                    deferRetry + 1), 60_000L);
            return;
        }
        final Jobs.Job job = Jobs.find(this, jobId);
        if (job == null) {
            finishJobRun();
            return;
        }
        final String occurrence = manual
                ? job.id + "@manual" + System.currentTimeMillis()
                : job.occurrenceKey(scheduled);
        if (!manual && occurrence.equals(job.lastRunKey)) {
            finishJobRun();
            return;
        }
        if (!runningOccurrences.add(occurrence)) {
            return; // already running this occurrence
        }
        jobRunning = true;
        acquireWakeLock();
        ensureWebView();
        webView.onResume();
        webView.resumeTimers();

        String target;
        if (job.targetType == Jobs.TARGET_URL && job.targetUrl != null
                && job.targetUrl.startsWith("http")) {
            target = job.targetUrl;
        } else if (job.targetType == Jobs.TARGET_CURRENT) {
            Store.State state = Store.loadState(this, slot());
            target = state.lastUrl != null && state.lastUrl.startsWith("http")
                    && !Store.isRemovedAppUrl(state.lastUrl)
                    ? state.lastUrl : Store.homeUrlForSlot(this, slot());
        } else {
            target = Store.homeUrlForSlot(this, slot());
        }
        AutoLog.add(this, slot(), "job",
                (manual ? "Gửi ngay" : late ? "Chạy bù" : "Chạy theo lịch")
                        + ": " + Scheduler.snippet(job.prompt)
                        + (job.attachments.isEmpty() ? ""
                                : " · " + job.attachments.size() + " file đính kèm"));
        // Prepare attachments (present files only; missing ones are named
        // in the result, never silently dropped).
        attachDelivered = false;
        attachFailedNames = "";
        automationAttachUris = null;
        java.util.List<Uri> uris = new java.util.ArrayList<>();
        StringBuilder missing = new StringBuilder();
        for (Jobs.Attachment at : job.attachments) {
            if (at.file(this).isFile()) {
                uris.add(AttachProvider.uriFor(at));
            } else {
                if (missing.length() > 0) missing.append(", ");
                missing.append(at.name);
            }
        }
        attachFailedNames = missing.toString();
        webView.loadUrl(target);
        if (!uris.isEmpty()) {
            automationAttachUris = uris.toArray(new Uri[0]);
            handler.postDelayed(() -> tryAttach(job, occurrence, manual, 0), 4000);
        } else {
            handler.postDelayed(() -> trySend(job, occurrence, manual, 0), 4000);
        }
        // Hard timeout so a stuck page never holds the service forever.
        long timeoutMs = job.attachments.isEmpty() ? 90_000 : 150_000;
        handler.postDelayed(() -> {
            if (runningOccurrences.contains(occurrence)) {
                completeJob(job, occurrence, manual, false,
                        "Quá thời gian chờ trang Muse");
            }
        }, timeoutMs);
    }

    private void tryAttach(final Jobs.Job job, final String occurrence,
                           final boolean manual, final int attempt) {
        if (!runningOccurrences.contains(occurrence) || webView == null) return;
        webView.evaluateJavascript(AutoEngine.ATTACH_CLICK_SCRIPT, value -> {
            handler.postDelayed(() -> {
                if (!runningOccurrences.contains(occurrence)) return;
                if (attachDelivered) {
                    waitAttachmentPreview(job, occurrence, manual, 0);
                } else if (attempt < 3) {
                    tryAttach(job, occurrence, manual, attempt + 1);
                } else {
                    // Never silent: send the text, name the missing files.
                    StringBuilder names = new StringBuilder(attachFailedNames);
                    for (Jobs.Attachment at : job.attachments) {
                        if (at.file(this).isFile()) {
                            if (names.length() > 0) names.append(", ");
                            names.append(at.name);
                        }
                    }
                    attachFailedNames = names.toString();
                    automationAttachUris = null;
                    AutoLog.add(this, slot(), "job",
                            "Không đính kèm được file: " + attachFailedNames);
                    trySend(job, occurrence, manual, 0);
                }
            }, 2500);
        });
    }

    private void waitAttachmentPreview(final Jobs.Job job, final String occurrence,
                                       final boolean manual, final int check) {
        if (!runningOccurrences.contains(occurrence) || webView == null) return;
        java.util.List<String> names = new java.util.ArrayList<>();
        for (Jobs.Attachment at : job.attachments) names.add(at.name);
        webView.evaluateJavascript(AutoEngine.attachmentPreviewScript(names), value -> {
            String result = value == null ? "" : value.replace("\"", "");
            if ("ready".equals(result) || check >= 8) {
                automationAttachUris = null;
                // Let the upload settle before filling + sending.
                handler.postDelayed(() -> trySend(job, occurrence, manual, 0), 2000);
            } else {
                handler.postDelayed(
                        () -> waitAttachmentPreview(job, occurrence, manual, check + 1), 2500);
            }
        });
    }

    private void trySend(final Jobs.Job job, final String occurrence, final boolean manual,
                         final int attempt) {
        if (!runningOccurrences.contains(occurrence) || webView == null) return;
        webView.evaluateJavascript(AutoEngine.composerScript(job.prompt), value -> {
            String result = value == null ? "" : value.replace("\"", "");
            if ("sent".equals(result) || "filled-no-send".equals(result)) {
                handler.postDelayed(() -> verifySent(job, occurrence, manual, attempt, 0), 2500);
            } else if (attempt < 14) {
                handler.postDelayed(() -> trySend(job, occurrence, manual, attempt + 1), 3000);
            } else {
                completeJob(job, occurrence, manual, false,
                        "Không tìm thấy ô nhập tin nhắn của Muse (trang chưa tải xong, "
                                + "chưa đăng nhập, hoặc giao diện Muse đã thay đổi)");
            }
        });
    }

    private void verifySent(final Jobs.Job job, final String occurrence, final boolean manual,
                            final int attempt, final int check) {
        if (!runningOccurrences.contains(occurrence) || webView == null) return;
        webView.evaluateJavascript(AutoEngine.COMPOSER_EMPTY_SCRIPT, value -> {
            String result = value == null ? "" : value.replace("\"", "");
            if ("empty".equals(result)) {
                completeJob(job, occurrence, manual, true, null);
            } else if (check < 5) {
                handler.postDelayed(
                        () -> verifySent(job, occurrence, manual, attempt, check + 1), 2500);
            } else if (attempt < 2) {
                // Composer still has text: reload target once and retry.
                // No auto reload; retry send on existing page.
                handler.postDelayed(() -> trySend(job, occurrence, manual, attempt + 10), 5000);
            } else {
                completeJob(job, occurrence, manual, false,
                        "Đã điền nội dung nhưng chưa xác nhận được đã gửi");
            }
        });
    }

    private void completeJob(Jobs.Job job, String occurrence, boolean manual,
                             boolean success, String error) {
        if (!runningOccurrences.remove(occurrence)) return;
        Store.Account account = Store.loadAccount(this, slot());
        automationAttachUris = null;
        boolean missingFiles = success && attachFailedNames != null
                && !attachFailedNames.isEmpty();
        String text = (success ? "Đã gửi việc: " : "Gửi việc thất bại: ")
                + Scheduler.snippet(job.prompt)
                + (error != null ? " — " + error : "")
                + (missingFiles ? " — gửi thiếu file: " + attachFailedNames : "");
        AutoLog.add(this, slot(), "job", text);
        Notify.show(this, Notify.CH_JOB, 4000 + slot(), slot(),
                (missingFiles ? "Đã gửi việc, thiếu file · "
                        : success ? "Đã gửi việc theo lịch · " : "Gửi việc thất bại · ")
                        + account.displayName(),
                text + " Chạm để mở tài khoản.");
        job.lastResultAt = System.currentTimeMillis();
        if (success && !missingFiles) {
            job.lastError = "";
            job.retryCount = 0;
            if (!manual) Scheduler.advanceAfterRun(this, job, occurrence);
            else Jobs.upsert(this, job);
        } else if (!manual) {
            // 1.9.17: failure never loses the schedule. Retry in
            // 15 min up to 3 times, then keep it enabled with no
            // next run for manual "Gửi ngay"; error stays visible.
            job.retryCount++;
            job.lastError = error != null ? error
                    : "Gửi thiếu file: " + attachFailedNames;
            job.enabled = true;
            job.nextRun = ScheduleLogic.retryNextRun(
                    System.currentTimeMillis(), job.retryCount);
            Jobs.upsert(this, job);
            Scheduler.schedule(this, job);
            AutoLog.add(this, slot(), "job",
                    job.nextRun > 0
                            ? "Sẽ tự gửi lại sau 15 phút (lần "
                                    + job.retryCount + "/"
                                    + ScheduleLogic.MAX_RETRIES + ")"
                            : "Đã giữ lịch để gửi lại bằng nút Gửi ngay");
        } else {
            job.lastError = error != null ? error
                    : "Gửi thiếu file: " + attachFailedNames;
            Jobs.upsert(this, job);
        }
        try {
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {
        }
        finishJobRun();
    }

    // ---------- Team Muse coordination step execution ----------
    // Reuses the same primitives as scheduled jobs (service WebView,
    // attach via file chooser, composer fill+send, auto-download /
    // silent-approve-except-payment observer), then waits for the reply
    // and captures the page text tail for TeamStore to collect/parse.

    private static final String CAPTURE_SCRIPT =
            "(function(){try{window.scrollTo(0,document.body.scrollHeight);}catch(e){}"
                    + "return (document.body?document.body.innerText:'').slice(-12000);})();";

    private void runTeamStep(final long workflowId, final String stepKey,
                             Store.Account account) {
        final TeamStore.StepSpec spec = TeamStore.stepSpec(this, workflowId, stepKey);
        if (spec == null || spec.slot != slot()) {
            return; // stale step key: already completed/superseded, do nothing
        }
        final String occurrence = "team:" + stepKey;
        teamSendVerified = false;
        if (runningOccurrences.contains(occurrence)) {
            return; // already executing this exact step
        }
        if (jobRunning || !runningOccurrences.isEmpty()) {
            // Prompt NOT sent: TeamStore reschedules, no double-send risk.
            TeamStore.onStepBusy(this, workflowId, stepKey);
            return;
        }
        if (!TeamStore.claimStepService(this, workflowId, stepKey)) {
            // A service already took this step (process died / intent
            // redelivered): never re-send the prompt, only capture the
            // reply that may already be in the chat.
            spec.captureOnly = true;
            spec.waitMillis = 60_000L;
            teamSendVerified = true;
            AutoLog.add(this, slot(), "team",
                    "Bước " + TeamEngine.stepLabel(spec.step)
                    + " được khởi động lại, chỉ đọc lại kết quả, không gửi trùng");
        }
        runningOccurrences.add(occurrence);
        jobRunning = true;
        teamLastCaptured = "";
        teamMarkerSeenAt = 0;
        startForegroundCompat(5000 + slot(), Notify.teamRunningNotification(
                this, slot(), account.displayName(),
                TeamEngine.stepLabel(spec.step) + " vòng " + spec.round));
        acquireWakeLock(20 * 60 * 1000L);
        ensureWebView();
        webView.onResume();
        webView.resumeTimers();
        AutoLog.add(this, slot(), "team",
                "Bước " + TeamEngine.stepLabel(spec.step) + " vòng " + spec.round
                + (spec.attachments.isEmpty() ? ""
                        : " · " + spec.attachments.size() + " file đính kèm"));
        attachDelivered = false;
        attachFailedNames = "";
        automationAttachUris = null;
        webView.loadUrl(spec.targetUrl);
        if (spec.captureOnly) {
            handler.postDelayed(() -> waitTeamReply(spec, workflowId, stepKey,
                    occurrence, System.currentTimeMillis(), "", 0), 8000);
        } else if (!spec.attachments.isEmpty()) {
            java.util.List<Uri> uris = new java.util.ArrayList<>();
            for (Jobs.Attachment at : spec.attachments) {
                uris.add(AttachProvider.uriFor(at));
            }
            automationAttachUris = uris.toArray(new Uri[0]);
            handler.postDelayed(() -> tryTeamAttach(spec, workflowId, stepKey,
                    occurrence, 0), 4000);
        } else {
            handler.postDelayed(() -> tryTeamSend(spec, workflowId, stepKey,
                    occurrence, 0), 4000);
        }
        // Hard timeout: report whatever was captured, never hang forever.
        handler.postDelayed(() -> {
            if (runningOccurrences.contains(occurrence)) {
                completeTeamStep(workflowId, stepKey, occurrence, teamSendVerified,
                        teamLastCaptured,
                        teamSendVerified ? null
                                : "Quá thời gian chờ trang Muse ở bước "
                                        + TeamEngine.stepLabel(spec.step));
            }
        }, spec.waitMillis + 180_000L);
    }

    private void tryTeamAttach(final TeamStore.StepSpec spec, final long workflowId,
                               final String stepKey, final String occurrence,
                               final int attempt) {
        if (!runningOccurrences.contains(occurrence) || webView == null) return;
        webView.evaluateJavascript(AutoEngine.ATTACH_CLICK_SCRIPT, value -> {
            handler.postDelayed(() -> {
                if (!runningOccurrences.contains(occurrence)) return;
                if (attachDelivered) {
                    waitTeamAttachmentPreview(spec, workflowId, stepKey, occurrence, 0);
                } else if (attempt < 3) {
                    tryTeamAttach(spec, workflowId, stepKey, occurrence, attempt + 1);
                } else if (TeamEngine.STEP_REPORT.equals(spec.step)) {
                    // Report text matters most; send it and name the gap.
                    automationAttachUris = null;
                    AutoLog.add(this, slot(), "team",
                            "Báo cáo gửi thiếu file đính kèm (không mở được hộp chọn file)");
                    tryTeamSend(spec, workflowId, stepKey, occurrence, 0);
                } else {
                    // Never send a Làm/Kiểm/Chốt prompt without its files:
                    // the next Muse would judge/produce garbage.
                    completeTeamStep(workflowId, stepKey, occurrence, false, "",
                            "Không đính kèm được file vào chat Muse (giao diện "
                                    + "Muse có thể đã thay đổi), dừng để tránh "
                                    + "gửi prompt thiếu file");
                }
            }, 2500);
        });
    }

    private void waitTeamAttachmentPreview(final TeamStore.StepSpec spec,
                                           final long workflowId,
                                           final String stepKey,
                                           final String occurrence, final int check) {
        if (!runningOccurrences.contains(occurrence) || webView == null) return;
        java.util.List<String> names = new java.util.ArrayList<>();
        for (Jobs.Attachment at : spec.attachments) names.add(at.name);
        webView.evaluateJavascript(AutoEngine.attachmentPreviewScript(names), value -> {
            String result = value == null ? "" : value.replace("\"", "");
            if ("ready".equals(result) || check >= 8) {
                automationAttachUris = null;
                handler.postDelayed(() -> tryTeamSend(spec, workflowId, stepKey,
                        occurrence, 0), 2000);
            } else {
                handler.postDelayed(() -> waitTeamAttachmentPreview(spec, workflowId,
                        stepKey, occurrence, check + 1), 2500);
            }
        });
    }

    private void tryTeamSend(final TeamStore.StepSpec spec, final long workflowId,
                             final String stepKey, final String occurrence,
                             final int attempt) {
        if (!runningOccurrences.contains(occurrence) || webView == null) return;
        webView.evaluateJavascript(AutoEngine.composerScript(spec.prompt), value -> {
            String result = value == null ? "" : value.replace("\"", "");
            if ("sent".equals(result) || "filled-no-send".equals(result)) {
                handler.postDelayed(() -> verifyTeamSent(spec, workflowId, stepKey,
                        occurrence, attempt, 0), 2500);
            } else if (attempt < 14) {
                handler.postDelayed(() -> tryTeamSend(spec, workflowId, stepKey,
                        occurrence, attempt + 1), 3000);
            } else {
                completeTeamStep(workflowId, stepKey, occurrence, false, "",
                        "Không tìm thấy ô nhập tin nhắn của Muse (trang chưa tải "
                                + "xong, chưa đăng nhập, hoặc giao diện Muse đã thay đổi)");
            }
        });
    }

    private void verifyTeamSent(final TeamStore.StepSpec spec, final long workflowId,
                                final String stepKey, final String occurrence,
                                final int attempt, final int check) {
        if (!runningOccurrences.contains(occurrence) || webView == null) return;
        webView.evaluateJavascript(AutoEngine.COMPOSER_EMPTY_SCRIPT, value -> {
            String result = value == null ? "" : value.replace("\"", "");
            if ("empty".equals(result)) {
                teamSendVerified = true;
                handler.postDelayed(() -> waitTeamReply(spec, workflowId, stepKey,
                        occurrence, System.currentTimeMillis(), "", 0), 5000);
            } else if (check < 5) {
                handler.postDelayed(() -> verifyTeamSent(spec, workflowId, stepKey,
                        occurrence, attempt, check + 1), 2500);
            } else if (attempt < 2) {
                // No auto reload; retry send on existing page.
                handler.postDelayed(() -> tryTeamSend(spec, workflowId, stepKey,
                        occurrence, attempt + 10), 5000);
            } else {
                completeTeamStep(workflowId, stepKey, occurrence, false, "",
                        "Đã điền nội dung nhưng chưa xác nhận được đã gửi");
            }
        });
    }

    /**
     * Poll the page text until the reply marker appears and the text
     * settles, the text settles without a marker, or the wait budget ends.
     * Captured text goes to TeamStore either way (best-effort); only a
     * failed send is an error here.
     */
    private void waitTeamReply(final TeamStore.StepSpec spec, final long workflowId,
                               final String stepKey, final String occurrence,
                               final long waitStartedAt, final String lastText,
                               final int stablePolls) {
        if (!runningOccurrences.contains(occurrence) || webView == null) return;
        webView.evaluateJavascript(CAPTURE_SCRIPT, value -> {
            if (!runningOccurrences.contains(occurrence)) return;
            String text = unescapeJsString(value);
            if (text.length() > 0) teamLastCaptured = text;
            long elapsed = System.currentTimeMillis() - waitStartedAt;
            boolean marker;
            if (TeamEngine.STEP_KIEM.equals(spec.step) || spec.captureOnly) {
                marker = TeamEngine.parseVerdict(text, spec.token)
                        != TeamEngine.VERDICT_UNKNOWN;
            } else if (TeamEngine.STEP_REPORT.equals(spec.step)) {
                marker = true; // send already verified; one capture is enough
            } else {
                marker = TeamEngine.hasCompletionMarker(text, spec.token);
            }
            int stable = text.equals(lastText) && !text.isEmpty()
                    ? stablePolls + 1 : 0;
            if (marker && teamMarkerSeenAt == 0) {
                teamMarkerSeenAt = System.currentTimeMillis();
            }
            // Give auto-download a buffer to land the result file in
            // Downloads before TeamStore collects it.
            boolean downloadBufferDone = spec.captureOnly
                    || TeamEngine.STEP_REPORT.equals(spec.step)
                    || (teamMarkerSeenAt > 0
                            && System.currentTimeMillis() - teamMarkerSeenAt >= 15_000L);
            boolean settledNoMarker = stable >= 4 && elapsed > 120_000L;
            if ((marker && stable >= 1 && downloadBufferDone)
                    || settledNoMarker || elapsed > spec.waitMillis) {
                completeTeamStep(workflowId, stepKey, occurrence, true,
                        teamLastCaptured, null);
                return;
            }
            long pollMs = spec.captureOnly
                    || TeamEngine.STEP_REPORT.equals(spec.step) ? 10_000L : 20_000L;
            handler.postDelayed(() -> waitTeamReply(spec, workflowId, stepKey,
                    occurrence, waitStartedAt, text, stable), pollMs);
        });
    }

    private void completeTeamStep(long workflowId, String stepKey, String occurrence,
                                  boolean success, String captured, String error) {
        if (!runningOccurrences.remove(occurrence)) return;
        automationAttachUris = null;
        try {
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {
        }
        TeamStore.onStepFinished(this, workflowId, stepKey, success, captured, error);
        finishJobRun();
    }

    /** evaluateJavascript returns a JSON-quoted string; decode it. */
    private static String unescapeJsString(String value) {
        if (value == null || value.equals("null")) return "";
        try {
            Object decoded = new org.json.JSONTokener(value).nextValue();
            return decoded instanceof String ? (String) decoded : "";
        } catch (Exception e) {
            return "";
        }
    }

    private void finishJobRun() {
        jobRunning = false;
        releaseWakeLock();
        Store.Account account = Store.loadAccount(this, slot());
        if (keepAliveActive || account.keepAlive) {
            keepAliveActive = true;
            startForegroundCompat(5000 + slot(),
                    Notify.keepAliveNotification(this, slot(), account.displayName()));
        } else {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    }

    private void acquireWakeLock() {
        acquireWakeLock(5 * 60 * 1000L);
    }

    private void acquireWakeLock(long timeoutMs) {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                        "MuseLEHA:job-" + slot());
                wakeLock.acquire(timeoutMs);
            }
        } catch (Exception ignored) {
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {
        }
        wakeLock = null;
    }

    private void registerCloseReceiver() {
        closeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (Store.ACTION_CLOSE_ALL.equals(intent.getAction())
                        && intent.getBooleanExtra(Store.EXTRA_FORCE, false)) {
                    // Backup/restore/delete: release profile files completely.
                    try {
                        CookieManager.getInstance().flush();
                    } catch (Exception ignored) {
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    stopSelf();
                    handler.postDelayed(() -> Process.killProcess(Process.myPid()), 300);
                }
            }
        };
        IntentFilter filter = new IntentFilter(Store.ACTION_CLOSE_ALL);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(closeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(closeReceiver, filter);
        }
    }

    @Override
    public void onDestroy() {
        if (closeReceiver != null) {
            try { unregisterReceiver(closeReceiver); } catch (Exception ignored) {}
        }
        releaseWakeLock();
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
