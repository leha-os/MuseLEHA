package com.leha.museleha;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Launcher + main-process host for backup/restore/general settings.
 * No home grid: launching the app goes straight to the last account.
 * This process never creates a WebView.
 */
public class MainActivity extends Activity {
    public static final String EXTRA_ACTION = "action";
    public static final String EXTRA_SLOT = "slot";
    public static final String EXTRA_RETURN_SLOT = "returnSlot";

    private static final int REQ_BACKUP_CREATE = 51;
    private static final int REQ_RESTORE_OPEN = 52;
    private static final int REQ_AUTOBACKUP_TREE = 54;
    private static final int REQ_WIREGUARD_OPEN = 55;
    private String pendingWireguardProfileId = "";

    private char[] pendingBackupPassword;
    private AlertDialog progressDialog;
    private TextView progressText;
    private int returnSlot;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.applyWindowChrome(this);
        Notify.ensureChannels(this);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 53);
        }
        // Scheduler/file work off the main thread: launcher must route
        // to the warm account instantly.
        new Thread(() -> Scheduler.scheduleAll(MainActivity.this),
                "museleha-sched").start();
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        new Thread(() -> {
            Scheduler.checkMissed(MainActivity.this);
            Scheduler.scheduleAutoBackup(MainActivity.this);
        }, "museleha-sched").start();
        // Re-lock when returning to an already-open settings shell.
        if (shellBody != null) AppLock.check(this, null);
    }

    @Override
    protected void onPause() {
        AppLock.onPaused();
        super.onPause();
    }

    private void handleIntent(final Intent intent) {
        AppLock.check(this, () -> handleIntentUnlocked(intent));
    }

    private void handleIntentUnlocked(Intent intent) {
        String action = intent != null ? intent.getStringExtra(EXTRA_ACTION) : null;
        returnSlot = intent != null ? intent.getIntExtra(EXTRA_RETURN_SLOT, 0) : 0;
        if (action == null) {
            routeToAccount();
            finish();
            return;
        }
        switch (action) {
            case "backup":
                showShell("Sao lưu");
                startBackupFlow();
                break;
            case "restore":
                showShell("Khôi phục");
                startRestoreFlow();
                break;
            case "settings":
                showSettings();
                break;
            case "about":
                showAbout(false);
                break;
            case "deleteAccount": {
                int slot = intent.getIntExtra(EXTRA_SLOT, 0);
                showShell("Xoá tài khoản");
                if (slot >= 1 && slot <= Store.SLOTS) {
                    doDeleteAccount(Store.loadAccount(this, slot));
                } else {
                    finish();
                }
                break;
            }
            case "delete": {
                int slot = intent.getIntExtra(EXTRA_SLOT, 0);
                showShell("Xoá dữ liệu");
                if (slot >= 1 && slot <= Store.SLOTS) {
                    doDeleteData(Store.loadAccount(this, slot));
                } else {
                    finish();
                }
                break;
            }
            default:
                routeToAccount();
                finish();
                break;
        }
    }

    /** Straight into the last-used account (first run: account 1). */
    private void routeToAccount() {
        List<Store.Account> accounts = Store.loadAccounts(this);
        int last = Store.lastSlot(this);
        Store.Account target = null;
        for (Store.Account a : accounts) {
            if (a.slot == last && a.used() && !a.off) target = a;
        }
        if (target == null) {
            for (Store.Account a : accounts) {
                if (a.used() && !a.off) { target = a; break; }
            }
        }
        if (target == null) {
            // All accounts Off: open the first so On stays reachable.
            for (Store.Account a : accounts) {
                if (a.used()) { target = a; break; }
            }
        }
        if (target == null) {
            target = accounts.get(0);
            target.name = "Muse 1";
            target.createdAt = System.currentTimeMillis();
            Store.saveAccount(this, target);
        }
        Store.openSlot(this, target.slot);
    }

    private void returnToAccount() {
        if (returnSlot >= 1 && returnSlot <= Store.SLOTS
                && Store.loadAccount(this, returnSlot).used()) {
            Store.openSlot(this, returnSlot);
            finish();
        } else {
            routeToAccount();
            finish();
        }
    }

    // ---------- shell / settings UI ----------

    private LinearLayout shellBody;
    private Runnable shellBackAction;

    private void showShell(String title) {
        shellBackAction = null;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));
        root.addView(header(title));
        shellBody = new LinearLayout(this);
        shellBody.setOrientation(LinearLayout.VERTICAL);
        root.addView(shellBody, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private View header(String title) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(Ui.dp(this, Ui.HEADER_HEIGHT_DP));
        bar.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP));
        bar.addView(Ui.iconButton(this, R.drawable.ic_arrow_left, "Quay lại",
                Ui.text(this), v -> {
                    if (shellBackAction != null) shellBackAction.run();
                    else finish();
                }));
        bar.addView(Ui.logo(this, Ui.ICON_BOX_DP));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(this, 8), 0, 0, 0);
        TextView t = Ui.label(this, title, Ui.PAGE_TITLE_SP, Ui.text(this), true);
        t.setSingleLine(true);
        texts.addView(t);
        TextView sub = Ui.label(this, "MuseLEHA", Ui.SECTION_SP,
                Ui.muted(this), false);
        sub.setSingleLine(true);
        texts.addView(sub);
        bar.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(Ui.iconButton(this,
                Ui.night(this) ? R.drawable.ic_sun : R.drawable.ic_moon,
                Ui.night(this) ? "Sáng" : "Tối", Ui.text(this), v -> {
                    Ui.toggleTheme(this);
                    recreate();
                }));
        return bar;
    }

    private void themePicker() {
        String[] names = {"Hệ thống", "Sáng", "Tối", "Mono", "Warm", "Midnight"};
        String[] modes = {"system", "light", "dark", "mono", "warm", "midnight"};
        new android.app.AlertDialog.Builder(this)
                .setTitle("Kiểu giao diện")
                .setItems(names, (d, i) -> {
                    Ui.setThemeMode(this, modes[i]);
                    recreate();
                }).show();
    }

    private void showSettings() {
        showShell("Cài đặt chung");
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, Ui.dp(this, Ui.SPACING_DP * 3));

        content.addView(Ui.groupTitle(this, Ui.night(this)
                ? R.drawable.ic_sun : R.drawable.ic_moon, "Hiển thị"));
        LinearLayout display = Ui.card(this);
        display.addView(Ui.row(this, Ui.night(this) ? R.drawable.ic_moon
                        : R.drawable.ic_sun,
                "Giao diện tối", Ui.night(this) ? "Đang bật" : "Đang tắt",
                Ui.toggle(this, Ui.night(this), v -> {
                    Ui.toggleTheme(this);
                    recreate();
                }), null));
        display.addView(Ui.divider(this));
        display.addView(Ui.row(this, R.drawable.ic_star, "Kiểu giao diện",
                "Mono · Warm · Midnight · Sáng · Tối",
                Ui.valueChevron(this, Ui.themeName(this)),
                v -> themePicker()));
        content.addView(display);

        content.addView(Ui.groupTitle(this, R.drawable.ic_users, "Tự động"));
        LinearLayout auto = Ui.card(this);
        auto.addView(Ui.menuRow(this, R.drawable.ic_users,
                "Đội Muse phối hợp", "Làm · Kiểm chéo · Chốt",
                v -> openTeam()));
        auto.addView(Ui.divider(this));
        boolean enterSend = Store.enterToSend(this);
        auto.addView(Ui.row(this, R.drawable.ic_send,
                "Enter = Gửi",
                enterSend ? "Shift+Enter = xuống hàng"
                        : "Enter = xuống hàng · Shift+Enter = gửi",
                Ui.toggle(this, enterSend, v -> {
                    Store.putSetting(this, "enterToSend", v);
                    showSettings();
                }), null));
        content.addView(auto);

        content.addView(Ui.groupTitle(this, R.drawable.ic_folder, "Dữ liệu"));
        LinearLayout data = Ui.card(this);
        data.addView(Ui.menuRow(this, R.drawable.ic_save, "Sao lưu",
                null, v -> startBackupFlow()));
        data.addView(Ui.divider(this));
        data.addView(Ui.menuRow(this, R.drawable.ic_restore, "Khôi phục",
                null, v -> startRestoreFlow()));
        data.addView(Ui.divider(this));
        data.addView(Ui.menuRow(this, R.drawable.ic_trash, "Xoá bộ nhớ đệm",
                null, v -> confirmClearCache()));
        content.addView(data);

        content.addView(Ui.groupTitle(this, R.drawable.ic_user, "Tài khoản"));
        LinearLayout accounts = Ui.card(this);
        accounts.addView(Ui.menuRow(this, R.drawable.ic_users,
                "Hồ sơ", Store.loadProfiles(this).size()
                        + " hồ sơ · nhóm tài khoản, sandbox chung",
                v -> showProfiles()));
        accounts.addView(Ui.divider(this));
        accounts.addView(Ui.row(this, R.drawable.ic_layers,
                "Giữ sẵn khi chuyển", null,
                Ui.valueChevron(this, String.valueOf(Store.warmLimit(this))),
                v -> chooseWarmLimit()));
        accounts.addView(Ui.divider(this));
        accounts.addView(Ui.row(this, R.drawable.ic_zap, "Chế độ mượt",
                Store.smoothMode(this) ? "Đang bật" : "Đang tắt",
                Ui.toggle(this, Store.smoothMode(this), v -> {
                    Store.setSmoothMode(this, v);
                    showSettings();
                }), null));
        accounts.addView(Ui.divider(this));
        accounts.addView(Ui.row(this, R.drawable.ic_power, "Đóng tất cả",
                null, Ui.valueChevron(this, null), v -> {
                    closeAllAccountProcesses();
                    Toast.makeText(this, "Đã đóng tất cả", Toast.LENGTH_SHORT).show();
                    finish();
                }, true));
        content.addView(accounts);

        content.addView(Ui.groupTitle(this, R.drawable.ic_shield, "Bảo mật"));
        LinearLayout security = Ui.card(this);
        boolean lockOn = AppLock.enabled(this);
        security.addView(Ui.row(this, R.drawable.ic_lock, "Khoá ứng dụng",
                lockOn ? null : "PIN, tuỳ chọn vân tay/khuôn mặt",
                Ui.toggle(this, lockOn, v -> toggleLock(v)), null));
        if (lockOn) {
            security.addView(Ui.divider(this));
            security.addView(Ui.menuRow(this, R.drawable.ic_key,
                    "Đổi mã PIN", null,
                    v -> AppLock.confirmPin(this,
                            () -> AppLock.setPinDialog(this, this::showSettings))));
            security.addView(Ui.divider(this));
            security.addView(Ui.row(this, R.drawable.ic_fingerprint,
                    "Vân tay/khuôn mặt", null,
                    Ui.toggle(this, AppLock.biometricWanted(this), v -> {
                        Store.putSetting(this, "lockBiometric", v);
                        if (v && !AppLock.biometricAvailable(this)) {
                            Toast.makeText(this,
                                    "Máy chưa sẵn sàng sinh trắc học, vẫn dùng PIN",
                                    Toast.LENGTH_LONG).show();
                        }
                    }), null));
            security.addView(Ui.divider(this));
            security.addView(Ui.row(this, R.drawable.ic_clock,
                    "Khoá lại sau", null,
                    Ui.valueChevron(this, lockTimeoutLabel()),
                    v -> chooseLockTimeout()));
        }
        content.addView(security);

        content.addView(Ui.groupTitle(this, R.drawable.ic_archive,
                "Sao lưu tự động"));
        LinearLayout autoBackup = Ui.card(this);
        boolean abOn = Store.settingBool(this, "autoBackupEnabled", false);
        autoBackup.addView(Ui.row(this, R.drawable.ic_archive,
                "Bật sao lưu tự động",
                "Luôn mã hoá bằng mật khẩu · chứa phiên đăng nhập",
                Ui.toggle(this, abOn, v -> {
                    Store.putSetting(this, "autoBackupEnabled", v);
                    if (v && !AutoBackup.hasPassphrase(this)) {
                        autoBackupPassDialog();
                    } else if (v
                            && AutoBackup.treeUri(this).isEmpty()) {
                        pickAutoBackupFolder();
                    }
                    Scheduler.scheduleAutoBackup(this);
                    showSettings();
                }), null));
        autoBackup.addView(Ui.divider(this));
        autoBackup.addView(Ui.menuRow(this, R.drawable.ic_key,
                "Mật khẩu sao lưu tự động",
                AutoBackup.hasPassphrase(this)
                        ? "Đã đặt (lưu mã hoá trên máy)"
                        : "Chưa đặt — sao lưu tự động chưa chạy",
                v -> autoBackupPassDialog()));
        autoBackup.addView(Ui.divider(this));
        autoBackup.addView(Ui.menuRow(this, R.drawable.ic_folder,
                "Thư mục lưu", AutoBackup.folderLabel(this),
                v -> pickAutoBackupFolder()));
        autoBackup.addView(Ui.divider(this));
        autoBackup.addView(Ui.row(this, R.drawable.ic_calendar, "Tần suất",
                null,
                Ui.valueChevron(this, AutoBackup.frequency(this) == 0
                        ? "Hằng ngày 02:00" : "Chủ nhật 02:00"),
                v -> chooseAutoBackupFrequency()));
        autoBackup.addView(Ui.divider(this));
        autoBackup.addView(Ui.row(this, R.drawable.ic_layers, "Giữ lại",
                null,
                Ui.valueChevron(this, AutoBackup.keepCount(this) + " bản"),
                v -> chooseAutoBackupKeep()));
        autoBackup.addView(Ui.divider(this));
        long abLast = AutoBackup.lastRun(this);
        String abSub = abLast > 0
                ? new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                        .format(new Date(abLast)) + " · " + AutoBackup.lastResult(this)
                : "Chưa chạy lần nào";
        autoBackup.addView(Ui.menuRow(this, R.drawable.ic_play,
                "Sao lưu ngay", abSub, v -> runAutoBackupNow()));
        content.addView(autoBackup);

        content.addView(Ui.groupTitle(this, R.drawable.ic_shield, "Quyền"));
        LinearLayout perms = Ui.card(this);
        boolean exact = Build.VERSION.SDK_INT < 31 || Scheduler.canExact(this);
        perms.addView(Ui.row(this, R.drawable.ic_bell, "Báo thức chính xác",
                null,
                Ui.valueChevron(this, exact ? "Đã cấp" : "Chưa cấp"),
                v -> {
                    if (!exact) openExactAlarmSettings();
                }));
        perms.addView(Ui.divider(this));
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean batteryOk = pm != null
                && pm.isIgnoringBatteryOptimizations(getPackageName());
        perms.addView(Ui.row(this, R.drawable.ic_battery, "Tối ưu pin",
                null,
                Ui.valueChevron(this, batteryOk ? "Đã tắt" : "Đang bật"),
                v -> {
                    if (!batteryOk) openBatterySettings();
                }));
        content.addView(perms);

        content.addView(Ui.groupTitle(this, R.drawable.ic_info, "Ứng dụng"));
        LinearLayout app = Ui.card(this);
        app.addView(Ui.row(this, R.drawable.ic_info, "Giới thiệu", null,
                Ui.valueChevron(this, "1.9.15"), v -> showAbout(true)));
        content.addView(app);

        scroll.addView(content);
        shellBody.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    /** 1.9.14 Hồ sơ management (main process): create/rename/
     *  delete profiles, move accounts. Delete moves accounts to
     *  Mặc định, never deletes accounts. */
    private void showProfiles() {
        showShell("Hồ sơ");
        shellBackAction = this::showSettings;
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, Ui.dp(this, Ui.SPACING_DP * 3));
        java.util.List<Profiles.Profile> profiles =
                Store.loadProfiles(this);
        java.util.List<Store.Account> accounts =
                Store.orderedAccounts(this);
        content.addView(Ui.groupTitle(this, R.drawable.ic_users,
                "Hồ sơ"));
        LinearLayout card = Ui.card(this);
        boolean first = true;
        for (final Profiles.Profile pr : profiles) {
            if (!first) card.addView(Ui.divider(this));
            first = false;
            int count = 0;
            for (Store.Account a : accounts) {
                if (a.used() && pr.id.equals(a.profileId)) count++;
            }
            LinearLayout trail = new LinearLayout(this);
            trail.setOrientation(LinearLayout.HORIZONTAL);
            trail.setGravity(Gravity.CENTER_VERTICAL);
            trail.addView(Ui.iconButton(this, R.drawable.ic_lock,
                    pr.locked() ? "Khoá hồ sơ (đang bật)"
                            : "Khoá hồ sơ bằng PIN",
                    Ui.text(this), v -> ProfileLockUi.managePin(
                            this, pr, this::showProfiles)));
            trail.addView(Ui.iconButton(this, R.drawable.ic_shield,
                    "WireGuard của hồ sơ", Ui.text(this),
                    v -> wireguardDialog(pr)));
            trail.addView(Ui.iconButton(this, R.drawable.ic_edit,
                    "Đổi tên hồ sơ", Ui.text(this),
                    v -> renameProfileDialog(pr)));
            if (!Profiles.DEFAULT_ID.equals(pr.id)) {
                trail.addView(Ui.iconButton(this, R.drawable.ic_trash,
                        "Xoá hồ sơ", Ui.danger(this), v ->
                                new AlertDialog.Builder(this)
                                        .setTitle("Xoá hồ sơ "
                                                + pr.name + "?")
                                        .setMessage("Tài khoản trong "
                                                + "hồ sơ chuyển về Mặc "
                                                + "định, không tài khoản "
                                                + "nào bị xoá.")
                                        .setPositiveButton("Xoá hồ sơ",
                                                (d, w) -> {
                                                    Profiles.Result r =
                                                            Store.deleteProfile(
                                                                    this,
                                                                    pr.id);
                                                    Toast.makeText(this,
                                                            r.ok ? "Đã xoá hồ sơ, chuyển "
                                                                    + r.moved
                                                                    + " tài khoản về Mặc định"
                                                                    : r.error,
                                                            Toast.LENGTH_LONG)
                                                            .show();
                                                    showProfiles();
                                                })
                                        .setNegativeButton("Huỷ", null)
                                        .show()));
            }
            card.addView(Ui.row(this, R.drawable.ic_users, pr.name,
                    count + " tài khoản"
                            + (pr.locked() ? " · đã khoá PIN" : "")
                            + (pr.wireguardEnc != null
                                    && !pr.wireguardEnc.isEmpty()
                                    ? " · WireGuard (chưa kết nối)"
                                    : ""),
                    trail, null));
        }
        card.addView(Ui.divider(this));
        card.addView(Ui.menuRow(this, R.drawable.ic_plus,
                "Tạo hồ sơ", null, v -> createProfileDialog()));
        content.addView(card);
        content.addView(Ui.groupTitle(this, R.drawable.ic_user,
                "Tài khoản theo hồ sơ"));
        LinearLayout accCard = Ui.card(this);
        boolean firstAcc = true;
        for (final Store.Account a : accounts) {
            if (!a.used()) continue;
            if (!firstAcc) accCard.addView(Ui.divider(this));
            firstAcc = false;
            accCard.addView(Ui.menuRow(this, R.drawable.ic_user,
                    a.displayName(),
                    "Hồ sơ " + Store.profileOf(this, a).name
                            + " · Sandbox "
                            + Profiles.sourceLabel(a.sandboxOverride)
                            + " · chạm để chuyển hồ sơ",
                    v -> moveAccountProfileDialog(a)));
        }
        if (firstAcc) {
            accCard.addView(Ui.menuRow(this, R.drawable.ic_user,
                    "Chưa có tài khoản", null, v -> {}));
        }
        content.addView(accCard);
        scroll.addView(content);
        shellBody.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    /** WireGuard per profile: paste/import .conf, validate,
     *  store encrypted (KeyStore). Honest NOT-connected label. */
    private void wireguardDialog(final Profiles.Profile pr0) {
        final Profiles.Profile pr = Profiles.byId(
                Store.loadProfiles(this), pr0.id);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        String current = pr.wireguardEnc == null
                || pr.wireguardEnc.isEmpty() ? ""
                : SandboxSecrets.decrypt(pr.wireguardEnc);
        TextView info = Ui.label(this,
                (current.isEmpty()
                        ? "Chưa có cấu hình WireGuard cho hồ sơ này. "
                        : "Đã lưu cấu hình mã hoá"
                                + (pr.wireguardName.isEmpty() ? ""
                                        : " (" + pr.wireguardName + ")")
                                + ". ")
                        + WireGuard.NOT_CONNECTED_LABEL,
                Ui.SECONDARY_SP, Ui.muted(this), false);
        info.setEllipsize(null);
        box.addView(info);
        if (!current.isEmpty()) {
            WireGuard.Result parsed = WireGuard.parse(current);
            if (parsed.ok) {
                TextView sum = Ui.label(this, parsed.config.summary()
                        + (WireGuard.isFullTunnel(parsed.config)
                                ? " · toàn bộ lưu lượng" : ""),
                        Ui.SECONDARY_SP, Ui.text(this), false);
                sum.setEllipsize(null);
                box.addView(sum);
            }
        }
        final EditText conf = new EditText(this);
        conf.setHint("Dán nội dung file .conf vào đây");
        conf.setMinLines(5);
        conf.setGravity(Gravity.TOP);
        Ui.styleInput(this, conf);
        box.addView(conf);
        final AlertDialog[] holder = new AlertDialog[1];
        java.util.List<Ui.Action> actions = new java.util.ArrayList<>();
        actions.add(new Ui.Action(R.drawable.ic_x, "Huỷ",
                false, false, null));
        if (!current.isEmpty()) {
            actions.add(new Ui.Action(R.drawable.ic_trash, "Xoá cấu hình",
                    false, true, false, () -> {
                        saveWireguard(pr, "", "");
                        holder[0].dismiss();
                        showProfiles();
                    }));
        }
        actions.add(new Ui.Action(R.drawable.ic_folder, "Nhập file .conf",
                false, false, false, () -> {
                    pendingWireguardProfileId = pr.id;
                    Intent intent = new Intent(
                            Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                    try {
                        startActivityForResult(intent,
                                REQ_WIREGUARD_OPEN);
                    } catch (Exception e) {
                        Toast.makeText(this,
                                "Không mở được trình chọn file",
                                Toast.LENGTH_SHORT).show();
                    }
                }));
        actions.add(new Ui.Action(R.drawable.ic_save, "Lưu mã hoá",
                true, false, false, () -> {
                    String text = conf.getText().toString();
                    WireGuard.Result r = WireGuard.parse(text);
                    if (!r.ok) {
                        Toast.makeText(this, r.error,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (!saveWireguard(pr, text, r.config.endpoint)) {
                        Toast.makeText(this,
                                "Máy không lưu được mã hoá — chưa lưu "
                                        + "gì (không lưu bản rõ)",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    holder[0].dismiss();
                    Toast.makeText(this,
                            "Đã lưu WireGuard mã hoá · chưa kết nối VPN",
                            Toast.LENGTH_LONG).show();
                    showProfiles();
                }));
        holder[0] = Ui.sheet(this, R.drawable.ic_shield,
                "WireGuard · " + pr.name, null, box, actions);
    }

    private boolean saveWireguard(Profiles.Profile pr, String confText,
                                  String name) {
        List<Profiles.Profile> list = Store.loadProfiles(this);
        for (Profiles.Profile p : list) {
            if (p.id.equals(pr.id)) {
                if (confText == null || confText.isEmpty()) {
                    p.wireguardEnc = "";
                    p.wireguardName = "";
                } else {
                    String enc = SandboxSecrets.encrypt(confText);
                    if (enc.isEmpty()) return false;
                    p.wireguardEnc = enc;
                    p.wireguardName = name == null ? "" : name;
                }
            }
        }
        Store.saveProfiles(this, list);
        return true;
    }

    private void createProfileDialog() {
        EditText input = new EditText(this);
        input.setHint("Tên hồ sơ, ví dụ: Khách A");
        input.setSingleLine(true);
        Ui.styleInput(this, input);
        new AlertDialog.Builder(this).setTitle("Tạo hồ sơ")
                .setView(input)
                .setPositiveButton("Tạo", (d, w) -> {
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
                    showProfiles();
                })
                .setNegativeButton("Huỷ", null).show();
    }

    private void renameProfileDialog(final Profiles.Profile pr) {
        EditText input = new EditText(this);
        input.setText(pr.name);
        input.setSingleLine(true);
        Ui.styleInput(this, input);
        new AlertDialog.Builder(this).setTitle("Đổi tên hồ sơ")
                .setView(input)
                .setPositiveButton("Lưu", (d, w) -> {
                    Profiles.Result r = Profiles.rename(
                            Store.loadProfiles(this), pr.id,
                            input.getText().toString());
                    if (!r.ok) {
                        Toast.makeText(this, r.error,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    Store.saveProfiles(this, r.profiles);
                    showProfiles();
                })
                .setNegativeButton("Huỷ", null).show();
    }

    private void moveAccountProfileDialog(final Store.Account a) {
        java.util.List<Profiles.Profile> profiles =
                Store.loadProfiles(this);
        String[] names = new String[profiles.size()];
        int current = 0;
        for (int i = 0; i < profiles.size(); i++) {
            names[i] = profiles.get(i).name;
            if (profiles.get(i).id.equals(a.profileId)) current = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(a.displayName() + " → hồ sơ")
                .setSingleChoiceItems(names, current, (d, which) -> {
                    a.profileId = profiles.get(which).id;
                    Store.saveAccount(this, a);
                    d.dismiss();
                    showProfiles();
                })
                .setNegativeButton("Huỷ", null).show();
    }

    /** Team Muse coordination screen. */
    private void openTeam() {
        Store.touchInternalNav(this);
        Intent i = new Intent();
        i.setClassName(getPackageName(), "com.leha.museleha.TeamActivity");
        if (returnSlot >= 1) i.putExtra("slot", returnSlot);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Chưa mở được Team Muse điều phối",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleLock(boolean on) {
        if (on) {
            if (AppLock.hasPin(this)) {
                Store.putSetting(this, "lockEnabled", true);
                showSettings();
            } else {
                AppLock.setPinDialog(this, this::showSettings);
                // Toggle visual resets on rebuild if user cancels.
                showSettings();
            }
        } else {
            AppLock.confirmPin(this, () -> {
                AppLock.clearPin(this);
                showSettings();
            });
            showSettings();
        }
    }

    private String lockTimeoutLabel() {
        int m = AppLock.timeoutMinutes(this);
        return m == 0 ? "Ngay khi rời app" : m + " phút";
    }

    private void chooseLockTimeout() {
        final int[] options = {0, 1, 5, 15};
        String[] labels = {"Ngay khi rời app", "1 phút", "5 phút", "15 phút"};
        int checked = 1;
        for (int i = 0; i < options.length; i++) {
            if (options[i] == AppLock.timeoutMinutes(this)) checked = i;
        }
        int[] icons = new int[labels.length];
        java.util.Arrays.fill(icons, R.drawable.ic_clock);
        Ui.choiceSheet(this, R.drawable.ic_clock, "Khoá lại sau",
                labels, icons, checked, which -> {
                    Store.putSetting(this, "lockTimeoutMin", options[which]);
                    showSettings();
                });
    }

    private void autoBackupPassDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView info = Ui.label(this,
                "Tệp sao lưu tự động chứa phiên đăng nhập nên luôn "
                        + "mã hoá. Mật khẩu chỉ lưu dạng mã hoá trên "
                        + "máy này; khôi phục ở máy khác cần nhập "
                        + "đúng mật khẩu này.",
                Ui.SECONDARY_SP, Ui.muted(this), false);
        info.setEllipsize(null);
        box.addView(info);
        final EditText pw = new EditText(this);
        pw.setHint("Mật khẩu (từ 6 ký tự)");
        pw.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Ui.styleInput(this, pw);
        box.addView(pw);
        final EditText pw2 = new EditText(this);
        pw2.setHint("Nhập lại mật khẩu");
        pw2.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Ui.styleInput(this, pw2);
        box.addView(pw2);
        final AlertDialog[] holder = new AlertDialog[1];
        holder[0] = Ui.sheet(this, R.drawable.ic_key,
                "Mật khẩu sao lưu tự động", null, box,
                java.util.Arrays.asList(Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_save, "Lưu mật khẩu",
                                () -> {
                    String p1 = pw.getText().toString();
                    if (p1.length() < 6
                            || !p1.equals(pw2.getText().toString())) {
                        Toast.makeText(this,
                                "Mật khẩu từ 6 ký tự và phải khớp",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (!AutoBackup.setPassphrase(this, p1)) {
                        Toast.makeText(this,
                                "Máy không lưu được mã hoá — chưa "
                                        + "lưu gì",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    holder[0].dismiss();
                    Scheduler.scheduleAutoBackup(this);
                    Toast.makeText(this,
                            "Đã đặt mật khẩu sao lưu tự động",
                            Toast.LENGTH_SHORT).show();
                    showSettings();
                })));
    }

    private void pickAutoBackupFolder() {
        Store.touchInternalNav(this);
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        try {
            startActivityForResult(intent, REQ_AUTOBACKUP_TREE);
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được trình chọn thư mục",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void chooseAutoBackupFrequency() {
        String[] labels = {"Hằng ngày 02:00", "Chủ nhật 02:00"};
        int[] icons = {R.drawable.ic_calendar, R.drawable.ic_calendar};
        Ui.choiceSheet(this, R.drawable.ic_calendar, "Tần suất sao lưu",
                labels, icons, AutoBackup.frequency(this), which -> {
                    Store.putSetting(this, "autoBackupFreq", which);
                    Scheduler.scheduleAutoBackup(this);
                    showSettings();
                });
    }

    private void chooseAutoBackupKeep() {
        final int[] options = {3, 5, 10};
        String[] labels = {"3 bản", "5 bản", "10 bản"};
        int checked = 1;
        for (int i = 0; i < options.length; i++) {
            if (options[i] == AutoBackup.keepCount(this)) checked = i;
        }
        int[] icons = new int[labels.length];
        java.util.Arrays.fill(icons, R.drawable.ic_archive);
        Ui.choiceSheet(this, R.drawable.ic_archive, "Giữ lại",
                labels, icons, checked, which -> {
                    Store.putSetting(this, "autoBackupKeep", options[which]);
                    showSettings();
                });
    }

    private void runAutoBackupNow() {
        if (!AutoBackup.hasPassphrase(this)) {
            autoBackupPassDialog();
            return;
        }
        if (AutoBackup.treeUri(this).isEmpty()) {
            pickAutoBackupFolder();
            return;
        }
        showProgress("Đang sao lưu tự động…");
        new Thread(() -> {
            String result = AutoBackup.runNow(this);
            runOnUiThread(() -> {
                hideProgress();
                Toast.makeText(this, result, Toast.LENGTH_LONG).show();
                showSettings();
            });
        }).start();
    }

    private void openExactAlarmSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được cài đặt", Toast.LENGTH_SHORT).show();
        }
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được cài đặt", Toast.LENGTH_SHORT).show();
        }
    }

    private void chooseWarmLimit() {
        final int[] options = {1, 2, 3, 5, 15};
        String[] labels = {"1 tài khoản", "2 tài khoản", "3 tài khoản",
                "5 tài khoản", "15 tài khoản"};
        int checked = 2;
        for (int i = 0; i < options.length; i++) {
            if (options[i] == Store.warmLimit(this)) checked = i;
        }
        int[] icons = new int[labels.length];
        java.util.Arrays.fill(icons, R.drawable.ic_layers);
        Ui.choiceSheet(this, R.drawable.ic_layers, "Giữ sẵn khi chuyển",
                labels, icons, checked, which -> {
                    Store.setWarmLimit(this, options[which]);
                    showSettings();
                });
    }

    private void confirmClearCache() {
        Ui.confirm(this, R.drawable.ic_trash, "Xoá bộ nhớ đệm?",
                "Đăng nhập vẫn được giữ.",
                R.drawable.ic_trash, "Xoá bộ nhớ đệm", true, () -> {
                    showProgress("Đang xoá…");
                    new Thread(() -> {
                        forceCloseAllAccountProcesses();
                        sleep(900);
                        Backup.clearAllCaches(this);
                        restartKeepAliveAccounts();
                        runOnUiThread(() -> {
                            hideProgress();
                            Toast.makeText(this, "Đã xoá bộ nhớ đệm",
                                    Toast.LENGTH_SHORT).show();
                            returnToAccount();
                        });
                    }).start();
                });
    }

    /**
     * About (1.9.7): one non-scrolling frame in the shell (header carries
     * the single "Giới thiệu" title — no duplicate sheet title). Large
     * padded logo (contain), name, description, four short features, one
     * info frame, GitHub/update buttons opening the releases page in the
     * system browser, compact Close.
     */
    private void showAbout(boolean fromSettings) {
        showShell("Giới thiệu");
        shellBackAction = fromSettings ? this::showSettings : this::finish;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 2),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 3));
        // Large logo, contain + ~14% inset inside Ui.logo (never cropped).
        box.addView(Ui.logo(this, 72));
        TextView name = Ui.label(this, "MuseLEHA", Ui.PAGE_TITLE_SP,
                Ui.text(this), true);
        name.setTypeface(Ui.fontBold(this));
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, Ui.dp(this, Ui.SPACING_DP * 2), 0, 0);
        box.addView(name);
        TextView desc = Ui.label(this,
                "Không gian làm việc đa tài khoản Muse trên Android và Windows.",
                Ui.FIELD_LABEL_SP, Ui.muted(this), false);
        desc.setGravity(Gravity.CENTER);
        desc.setEllipsize(null);
        desc.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
        box.addView(desc);

        String[] features = {
                "Quản lý tối đa 15 tài khoản độc lập",
                "Chuyển tài khoản nhanh, giữ phiên làm việc riêng",
                "Đội Muse phối hợp giao việc và kiểm chéo",
                "Tự duyệt, tự tải file và lịch gửi việc theo từng tài khoản"};
        int[] featureIcons = {R.drawable.ic_layers, R.drawable.ic_refresh,
                R.drawable.ic_users, R.drawable.ic_zap};
        LinearLayout featureBox = new LinearLayout(this);
        featureBox.setOrientation(LinearLayout.VERTICAL);
        featureBox.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP),
                Ui.dp(this, Ui.SPACING_DP * 3), Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
        for (int i = 0; i < features.length; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(this, Ui.SPACING_DP * 7));
            row.addView(Ui.icon(this, featureIcons[i], Ui.accent(this),
                    Ui.ICON_GLYPH_DP - 4));
            TextView ft = Ui.label(this, features[i], Ui.FIELD_LABEL_SP,
                    Ui.text(this), false);
            ft.setEllipsize(null);
            ft.setPadding(Ui.dp(this, Ui.SPACING_DP * 2), 0, 0, 0);
            row.addView(ft, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            featureBox.addView(row);
        }
        box.addView(featureBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // One info frame: label/value rows with dividers.
        LinearLayout info = Ui.groupedCard(this);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        infoLp.setMargins(0, Ui.dp(this, Ui.SPACING_DP * 3), 0, 0);
        info.setLayoutParams(infoLp);
        String[][] infoRows = {
                {"Phiên bản", "1.9.15"},
                {"Ngày phát hành", "27/12/2026"},
                {"Phát triển bởi", "Le Ha"},
                {"Copyright", "© 2026 Le Ha"},
                {"Giấy phép", "Apache License 2.0"}};
        for (int i = 0; i < infoRows.length; i++) {
            if (i > 0) info.addView(Ui.dividerInset(this, Ui.PAGE_MARGIN_DP));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(this, Ui.SPACING_DP * 8));
            row.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), 0,
                    Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
            TextView k = Ui.label(this, infoRows[i][0], Ui.SECONDARY_SP,
                    Ui.muted(this), false);
            row.addView(k, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView val = Ui.label(this, infoRows[i][1], Ui.FIELD_LABEL_SP,
                    Ui.text(this), true);
            val.setSingleLine(true);
            row.addView(val);
            info.addView(row);
        }
        box.addView(info);

        LinearLayout links = new LinearLayout(this);
        links.setOrientation(LinearLayout.HORIZONTAL);
        links.setPadding(0, Ui.dp(this, Ui.SPACING_DP * 3), 0, 0);
        View github = Ui.iconLabelButton(this, R.drawable.ic_globe, "GitHub",
                false, false, v -> openReleasesPage());
        links.addView(github, new LinearLayout.LayoutParams(0,
                Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP), 1f));
        View update = Ui.iconLabelButton(this, R.drawable.ic_download,
                "Kiểm tra cập nhật", true, false, v -> openReleasesPage());
        LinearLayout.LayoutParams upLp = new LinearLayout.LayoutParams(0,
                Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP), 1f);
        upLp.setMargins(Ui.dp(this, Ui.SPACING_DP * 2), 0, 0, 0);
        update.setLayoutParams(upLp);
        links.addView(update);
        box.addView(links, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        View close = Ui.iconLabelButton(this, R.drawable.ic_x, "Đóng",
                false, false, v -> {
                    if (fromSettings) showSettings();
                    else finish();
                });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, Ui.TOUCH_MIN_DP));
        closeLp.gravity = Gravity.CENTER_HORIZONTAL;
        closeLp.setMargins(0, Ui.dp(this, Ui.SPACING_DP * 2), 0, 0);
        close.setLayoutParams(closeLp);
        box.addView(close);
        shellBody.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Releases page in the system browser (not an in-app WebView). */
    private void openReleasesPage() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/leha-os/MuseLEHA/releases/latest")));
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được trình duyệt",
                    Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Delete an account entirely (1.7.4): profile/login, avatar, state,
     * schedules and settings of the slot are removed and the slot is
     * freed for +Thêm reuse. Deleting the active account moves to
     * another account; deleting the last one keeps one fresh empty
     * slot (same slot, cleared, ready to sign in again).
     */
    private void doDeleteAccount(final Store.Account a) {
        final String name = a.displayName();
        final int slot = a.slot;
        java.util.List<Integer> used = new java.util.ArrayList<>();
        for (Store.Account x : Store.loadAccounts(this)) {
            if (x.used()) used.add(x.slot);
        }
        final int fallback = DeleteLogic.fallbackSlot(used, slot);
        final boolean last = DeleteLogic.isLastAccount(used, slot);
        showProgress("Đang xoá tài khoản…");
        new Thread(() -> {
            a.keepAlive = false;
            Store.saveAccount(this, a);
            Scheduler.stopKeepAlive(this, slot);
            for (Jobs.Job j : Jobs.forSlot(this, slot)) {
                Scheduler.cancel(this, j);
            }
            Store.sendCloseSlot(this, slot);
            Store.removeFromOpenOrder(this, slot);
            sleep(900);
            killAccountProcesses();
            sleep(300);
            Backup.deleteRecursively(Store.profileDir(this, slot));
            Store.avatarFile(this, slot).delete();
            Store.deleteState(this, slot);
            Jobs.deleteForSlot(this, slot);
            AutoLog.clear(this, slot);
            TeamStore.pauseForDeletedSlot(this, slot);
            Store.resetAccount(a);
            if (last) {
                // Keep one empty slot so the app always opens somewhere.
                a.name = "Muse 1";
                a.createdAt = System.currentTimeMillis();
            }
            Store.saveAccount(this, a);
            Store.setLastSlot(this, last ? slot : fallback);
            runOnUiThread(() -> {
                hideProgress();
                Toast.makeText(this, "Đã xoá tài khoản " + name,
                        Toast.LENGTH_LONG).show();
                Store.openSlot(this, last ? slot : fallback);
                finish();
            });
        }).start();
    }

    private void doDeleteData(final Store.Account a) {
        showProgress("Đang xoá…");
        new Thread(() -> {
            a.keepAlive = false;
            Store.saveAccount(this, a);
            Scheduler.stopKeepAlive(this, a.slot);
            Store.sendCloseSlot(this, a.slot);
            Store.removeFromOpenOrder(this, a.slot);
            sleep(900);
            killAccountProcesses();
            sleep(300);
            Backup.deleteRecursively(Store.profileDir(this, a.slot));
            Store.avatarFile(this, a.slot).delete();
            a.note = "";
            a.pinned = false;
            Store.saveAccount(this, a);
            Store.deleteState(this, a.slot);
            Jobs.deleteForSlot(this, a.slot);
            AutoLog.clear(this, a.slot);
            runOnUiThread(() -> {
                hideProgress();
                Toast.makeText(this, "Đã xoá dữ liệu " + a.displayName(),
                        Toast.LENGTH_SHORT).show();
                returnToAccount();
            });
        }).start();
    }

    // ---------- process control ----------

    private void closeAllAccountProcesses() {
        Store.sendCloseAll(this, false);
        killAccountProcesses();
    }

    private void forceCloseAllAccountProcesses() {
        Store.sendCloseAll(this, true);
        killAccountProcesses();
    }

    private void restartKeepAliveAccounts() {
        for (Store.Account acc : Store.loadAccounts(this)) {
            if (acc.keepAlive && acc.used()) {
                Scheduler.startKeepAlive(this, acc.slot);
            }
        }
    }

    private void killAccountProcesses() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) am.killBackgroundProcesses(getPackageName());
        } catch (Exception ignored) {
        }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    // ---------- progress ----------

    private void showProgress(String text) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(this, Ui.PAGE_MARGIN_DP);
        box.setPadding(p, p, p, p);
        box.addView(new ProgressBar(this));
        progressText = Ui.label(this, text, Ui.ROW_TEXT_SP, Ui.text(this), false);
        progressText.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), 0, 0, 0);
        box.addView(progressText);
        progressDialog = new AlertDialog.Builder(this)
                .setView(box)
                .setCancelable(false)
                .create();
        progressDialog.show();
    }

    private void setProgressText(String text) {
        runOnUiThread(() -> {
            if (progressText != null) progressText.setText(text);
        });
    }

    private void hideProgress() {
        if (progressDialog != null) {
            progressDialog.dismiss();
            progressDialog = null;
            progressText = null;
        }
    }

    private LinearLayout dialogBox(View... views) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (View v : views) box.addView(v);
        return box;
    }

    // ---------- backup ----------

    private void startBackupFlow() {
        final EditText pw = new EditText(this);
        pw.setHint("Mật khẩu mã hoá (bắt buộc, từ 6 ký tự)");
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Ui.styleInput(this, pw);
        final EditText pw2 = new EditText(this);
        pw2.setHint("Nhập lại mật khẩu");
        pw2.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Ui.styleInput(this, pw2);
        LinearLayout warnRow = new LinearLayout(this);
        warnRow.setOrientation(LinearLayout.HORIZONTAL);
        warnRow.setGravity(Gravity.CENTER_VERTICAL);
        warnRow.addView(Ui.iconTile(this, R.drawable.ic_shield,
                Ui.warning(this), Ui.surfaceMuted(this)));
        TextView warn = Ui.label(this,
                "Tệp chứa phiên đăng nhập của mọi tài khoản — ai có tệp + mật khẩu đều vào được mà không cần đăng nhập lại. Giữ như giữ mật khẩu.",
                Ui.FIELD_LABEL_SP, Ui.muted(this), false);
        warn.setEllipsize(null);
        warnRow.addView(warn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Ui.sheet(this, R.drawable.ic_save, "Sao lưu", null,
                dialogBox(warnRow, Ui.fieldLabel(this, "Mật khẩu sao lưu"), pw,
                        Ui.fieldLabel(this, "Nhập lại mật khẩu"), pw2), java.util.Arrays.asList(
                        new Ui.Action(R.drawable.ic_x, "Huỷ", false, false,
                                this::finishIfShellEmpty),
                        Ui.primary(R.drawable.ic_save, "Tiếp tục sao lưu", () -> {
                    String p1 = pw.getText().toString();
                    if (p1.length() < 6) {
                        Toast.makeText(this,
                                "Mật khẩu sao lưu bắt buộc, từ 6 ký tự "
                                        + "(tệp chứa phiên đăng nhập)",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (!p1.equals(pw2.getText().toString())) {
                        Toast.makeText(this, "Mật khẩu không khớp",
                                Toast.LENGTH_LONG).show();
                        finishIfShellEmpty();
                        return;
                    }
                    pendingBackupPassword = p1.toCharArray();
                    String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)
                            .format(new Date());
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("application/octet-stream");
                    intent.putExtra(Intent.EXTRA_TITLE,
                            "MuseLEHA-backup-" + stamp + ".mleha");
                    try {
                        startActivityForResult(intent, REQ_BACKUP_CREATE);
                    } catch (Exception e) {
                        Toast.makeText(this, "Không mở được nơi lưu tệp",
                                Toast.LENGTH_LONG).show();
                        finishIfShellEmpty();
                    }
                }))).setOnCancelListener(d -> finishIfShellEmpty());
    }

    /** Backup/restore launched from the menu leaves an empty shell. */
    private void finishIfShellEmpty() {
        if (shellBody != null && shellBody.getChildCount() == 0) finish();
    }

    private void doBackup(final Uri destUri) {
        final char[] password = pendingBackupPassword;
        pendingBackupPassword = null;
        showProgress("Đang sao lưu…");
        new Thread(() -> {
            File tmpZip = new File(getCacheDir(), "backup-tmp.zip");
            File tmpOut = new File(getCacheDir(), "backup-tmp.mleha");
            try {
                forceCloseAllAccountProcesses();
                sleep(1100);
                killAccountProcesses();
                sleep(300);
                Backup.writeBackupZip(this, tmpZip);
                File toCopy = tmpZip;
                if (password != null) {
                    setProgressText("Đang mã hoá…");
                    try (InputStream in = new FileInputStream(tmpZip);
                         OutputStream out = new FileOutputStream(tmpOut)) {
                        Crypto.encrypt(in, out, password);
                    }
                    toCopy = tmpOut;
                }
                try (InputStream in = new FileInputStream(toCopy);
                     OutputStream out = getContentResolver().openOutputStream(destUri, "w")) {
                    if (out == null) throw new java.io.IOException("Không mở được tệp đích");
                    Backup.copy(in, out);
                }
                final long size = toCopy.length();
                restartKeepAliveAccounts();
                runOnUiThread(() -> {
                    hideProgress();
                    Ui.sheet(this, R.drawable.ic_check_circle, "Sao lưu xong",
                            Backup.humanSize(size)
                                    + (password != null ? " · có mật khẩu" : ""),
                            null, java.util.Collections.singletonList(
                                    Ui.primary(R.drawable.ic_check, "Xong",
                                            this::returnToAccount)))
                            .setOnCancelListener(d -> returnToAccount());
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    hideProgress();
                    Ui.sheet(this, R.drawable.ic_alert, "Sao lưu thất bại",
                            e.getMessage(), null,
                            java.util.Collections.singletonList(
                                    new Ui.Action(R.drawable.ic_x, "Đóng",
                                            true, false, this::returnToAccount)));
                });
            } finally {
                tmpZip.delete();
                tmpOut.delete();
                if (password != null) java.util.Arrays.fill(password, '\0');
            }
        }).start();
    }

    // ---------- restore ----------

    private void startRestoreFlow() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_RESTORE_OPEN);
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được trình chọn tệp", Toast.LENGTH_LONG).show();
            finishIfShellEmpty();
        }
    }

    private void doRestorePick(final Uri srcUri) {
        showProgress("Đang đọc tệp…");
        new Thread(() -> {
            File tmpIn = new File(getCacheDir(), "restore-in.mleha");
            try {
                try (InputStream in = getContentResolver().openInputStream(srcUri);
                     OutputStream out = new FileOutputStream(tmpIn)) {
                    if (in == null) throw new java.io.IOException("Không đọc được tệp");
                    Backup.copy(in, out);
                }
                byte[] head = new byte[Crypto.MAGIC.length];
                try (InputStream in = new FileInputStream(tmpIn)) {
                    int n = in.read(head);
                    if (n < head.length) throw new java.io.IOException("Tệp không hợp lệ");
                }
                if (Crypto.hasMagic(head)) {
                    runOnUiThread(() -> {
                        hideProgress();
                        askRestorePassword(tmpIn);
                    });
                } else {
                    validateAndConfirmRestore(tmpIn, null);
                }
            } catch (Exception e) {
                tmpIn.delete();
                runOnUiThread(() -> {
                    hideProgress();
                    restoreError(e.getMessage());
                });
            }
        }).start();
    }

    private void askRestorePassword(final File tmpIn) {
        final EditText pw = new EditText(this);
        pw.setHint("Mật khẩu");
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Ui.styleInput(this, pw);
        Ui.sheet(this, R.drawable.ic_lock, "Nhập mật khẩu sao lưu", null,
                dialogBox(Ui.fieldLabel(this, "Mật khẩu sao lưu"), pw), java.util.Arrays.asList(
                        new Ui.Action(R.drawable.ic_x, "Huỷ", false, false, () -> {
                            tmpIn.delete();
                            finishIfShellEmpty();
                        }),
                        Ui.primary(R.drawable.ic_key, "Giải mã", () -> {
                            String p = pw.getText().toString();
                            if (p.isEmpty()) {
                                tmpIn.delete();
                                finishIfShellEmpty();
                                return;
                            }
                            showProgress("Đang giải mã…");
                            new Thread(() -> validateAndConfirmRestore(
                                    tmpIn, p.toCharArray())).start();
                        }))).setOnCancelListener(d -> {
                            tmpIn.delete();
                            finishIfShellEmpty();
                        });
    }

    /**
     * Decrypt + extract + validate first; existing data is untouched on
     * wrong password / corrupt file.
     */
    private void validateAndConfirmRestore(final File tmpIn, final char[] password) {
        File tmpZip = new File(getCacheDir(), "restore-tmp.zip");
        File extractDir = new File(getCacheDir(), "restore-extract");
        try {
            File zipToRead = tmpIn;
            if (password != null) {
                try (InputStream in = new FileInputStream(tmpIn);
                     OutputStream out = new FileOutputStream(tmpZip)) {
                    Crypto.decrypt(in, out, password);
                } catch (Exception e) {
                    throw new java.io.IOException(
                            "Mật khẩu sai hoặc tệp hỏng. Dữ liệu hiện tại không đổi.");
                }
                zipToRead = tmpZip;
            }
            final Backup.Summary sum = Backup.extractAndValidate(zipToRead, extractDir);
            runOnUiThread(() -> {
                hideProgress();
                StringBuilder msg = new StringBuilder();
                if (sum.createdAt > 0) {
                    msg.append(new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                            .format(new Date(sum.createdAt))).append("\n");
                }
                msg.append(sum.slotsWithProfile.size())
                        .append(" tài khoản có dữ liệu đăng nhập.\n")
                        .append("Khôi phục sẽ ghi đè dữ liệu hiện tại.\n")
                        .append("PIN hồ sơ, WireGuard và mật khẩu "
                                + "proxy không nằm trong tệp sao lưu "
                                + "— đặt/nhập lại sau khi khôi phục.");
                Runnable cancelRestore = () -> {
                    Backup.deleteRecursively(extractDir);
                    tmpIn.delete();
                    tmpZip.delete();
                    finishIfShellEmpty();
                };
                Ui.sheet(this, R.drawable.ic_restore, "Khôi phục bản này?",
                        msg.toString(), null, java.util.Arrays.asList(
                                new Ui.Action(R.drawable.ic_x, "Huỷ",
                                        false, false, cancelRestore),
                                Ui.primary(R.drawable.ic_restore, "Khôi phục",
                                        () -> applyRestore(extractDir, sum))))
                        .setOnCancelListener(d -> cancelRestore.run());
            });
        } catch (Exception e) {
            Backup.deleteRecursively(extractDir);
            tmpIn.delete();
            tmpZip.delete();
            final String message = e.getMessage();
            runOnUiThread(() -> {
                hideProgress();
                restoreError(message);
            });
        } finally {
            if (password != null) java.util.Arrays.fill(password, '\0');
        }
    }

    private void applyRestore(final File extractDir, final Backup.Summary sum) {
        showProgress("Đang khôi phục…");
        new Thread(() -> {
            try {
                forceCloseAllAccountProcesses();
                sleep(1100);
                killAccountProcesses();
                sleep(300);
                Backup.applyRestore(this, extractDir);
                Scheduler.scheduleAll(this);
                restartKeepAliveAccounts();
                runOnUiThread(() -> {
                    hideProgress();
                    Ui.sheet(this, R.drawable.ic_check_circle,
                            "Khôi phục xong",
                            sum.slotsWithProfile.size()
                                    + " tài khoản. Không cần đăng nhập lại.",
                            null, java.util.Collections.singletonList(
                                    Ui.primary(R.drawable.ic_check, "Xong",
                                            this::returnToAccount)))
                            .setOnCancelListener(d -> returnToAccount());
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    hideProgress();
                    restoreError("Khôi phục thất bại: " + e.getMessage());
                });
            } finally {
                Backup.deleteRecursively(extractDir);
                new File(getCacheDir(), "restore-in.mleha").delete();
                new File(getCacheDir(), "restore-tmp.zip").delete();
            }
        }).start();
    }

    private void restoreError(String message) {
        Ui.sheet(this, R.drawable.ic_alert, "Không khôi phục được",
                message == null ? "Tệp không hợp lệ." : message, null,
                java.util.Collections.singletonList(
                        new Ui.Action(R.drawable.ic_x, "Đóng", true, false,
                                this::finishIfShellEmpty)))
                .setOnCancelListener(d -> finishIfShellEmpty());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            if (requestCode == REQ_BACKUP_CREATE) pendingBackupPassword = null;
            if (requestCode != REQ_AUTOBACKUP_TREE
                    && requestCode != REQ_WIREGUARD_OPEN) {
                finishIfShellEmpty();
            }
            return;
        }
        if (requestCode == REQ_BACKUP_CREATE) {
            doBackup(data.getData());
        } else if (requestCode == REQ_RESTORE_OPEN) {
            doRestorePick(data.getData());
        } else if (requestCode == REQ_WIREGUARD_OPEN) {
            try (InputStream in = getContentResolver()
                    .openInputStream(data.getData())) {
                String text = new String(in.readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
                WireGuard.Result r = WireGuard.parse(text);
                if (!r.ok) {
                    Toast.makeText(this, r.error, Toast.LENGTH_LONG)
                            .show();
                    return;
                }
                Profiles.Profile pr = Profiles.byId(
                        Store.loadProfiles(this),
                        pendingWireguardProfileId);
                if (saveWireguard(pr, text, r.config.endpoint)) {
                    Toast.makeText(this,
                            "Đã nhập WireGuard mã hoá · chưa kết nối VPN",
                            Toast.LENGTH_LONG).show();
                    showProfiles();
                } else {
                    Toast.makeText(this,
                            "Máy không lưu được mã hoá — chưa lưu gì",
                            Toast.LENGTH_LONG).show();
                }
            } catch (Exception e) {
                Toast.makeText(this, "Chưa đọc được file .conf",
                        Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_AUTOBACKUP_TREE) {
            Uri tree = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(tree,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            Store.putSetting(this, "autoBackupTreeUri", tree.toString());
            Store.putSetting(this, "autoBackupEnabled", true);
            Scheduler.scheduleAutoBackup(this);
            Toast.makeText(this, "Đã chọn thư mục sao lưu tự động",
                    Toast.LENGTH_SHORT).show();
            showSettings();
        }
    }
}
