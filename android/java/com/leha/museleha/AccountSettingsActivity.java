package com.leha.museleha;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Per-account settings (main process): compact grouped rows.
 * Detail screens (jobs, log) open only when tapped.
 */
public class AccountSettingsActivity extends Activity {
    public static final String EXTRA_SLOT = "slot";
    public static final String EXTRA_SECTION = "section";

    private static final int MODE_MAIN = 0;
    private static final int MODE_JOBS = 1;
    private static final int MODE_LOG = 2;

    private static final int REQ_ATTACH = 61;
    private static final int REQ_AVATAR = 62;

    private int slot;
    // Attachment staging while the job editor dialog is open.
    private Jobs.Job editingJob;
    private final java.util.List<Jobs.Attachment> pendingAdded = new java.util.ArrayList<>();
    private final java.util.List<Jobs.Attachment> pendingRemoved = new java.util.ArrayList<>();
    private LinearLayout attachBox;
    private TextView attachTotal;
    private int mode = MODE_MAIN;
    private LinearLayout root;
    private android.widget.FrameLayout headerAvatarBox;
    private LinearLayout content;
    private TextView titleView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        slot = getIntent().getIntExtra(EXTRA_SLOT, 1);
        if (slot < 1 || slot > Store.SLOTS) slot = 1;
        if ("jobs".equals(getIntent().getStringExtra(EXTRA_SECTION))) mode = MODE_JOBS;
        if (savedInstanceState != null) {
            mode = savedInstanceState.getInt("mode", mode);
        }
        Ui.applyWindowChrome(this);
        buildUi();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("mode", mode);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppLock.check(this, null);
        rebuild();
    }

    @Override
    protected void onPause() {
        AppLock.onPaused();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (mode != MODE_MAIN) {
            mode = MODE_MAIN;
            rebuild();
        } else {
            finish();
        }
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(Ui.dp(this, Ui.HEADER_HEIGHT_DP));
        header.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP));
        header.addView(Ui.iconButton(this, R.drawable.ic_arrow_left,
                "Quay lại", Ui.text(this), v -> onBackPressed()));
        Store.Account account = Store.loadAccount(this, slot);
        headerAvatarBox = new android.widget.FrameLayout(this);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(
                Ui.dp(this, Ui.ICON_BOX_DP), Ui.dp(this, Ui.ICON_BOX_DP));
        avLp.setMargins(Ui.dp(this, Ui.SPACING_DP), 0, Ui.dp(this, 12), 0);
        headerAvatarBox.setLayoutParams(avLp);
        refreshHeaderAvatar(account);
        header.addView(headerAvatarBox);
        LinearLayout titleTexts = new LinearLayout(this);
        titleTexts.setOrientation(LinearLayout.VERTICAL);
        titleView = Ui.label(this, account.displayName(), Ui.PAGE_TITLE_SP,
                Ui.text(this), true);
        titleView.setSingleLine(true);
        titleTexts.addView(titleView);
        TextView sub = Ui.label(this, "Cài đặt tài khoản · MuseLEHA",
                Ui.SECTION_SP, Ui.muted(this), false);
        sub.setSingleLine(true);
        titleTexts.addView(sub);
        header.addView(titleTexts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(Ui.iconButton(this,
                Ui.night(this) ? R.drawable.ic_sun : R.drawable.ic_moon,
                Ui.night(this) ? "Sáng" : "Tối", Ui.text(this), v -> {
                    Ui.toggleTheme(this);
                    recreate();
                }));
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, Ui.dp(this, Ui.SPACING_DP * 3));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private void refreshHeaderAvatar(Store.Account account) {
        if (headerAvatarBox == null) return;
        headerAvatarBox.removeAllViews();
        View avatar = Ui.avatarView(this, account, Ui.ICON_BOX_DP, Ui.ROW_TEXT_SP);
        avatar.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                Ui.dp(this, Ui.ICON_BOX_DP), Ui.dp(this, Ui.ICON_BOX_DP)));
        headerAvatarBox.addView(avatar);
    }

    private void save(Store.Account account) {
        Store.saveAccount(this, account);
    }

    /** 1.9.14: sandbox edits go to the profile when Theo hồ sơ
     *  (shared by the profile's inheriting accounts), or to this
     *  account only when Riêng. Display fields are pre-filled
     *  with the effective config in buildSandboxSection. */
    private void saveSandbox(Store.Account account) {
        if (account.sandboxOverride) {
            save(account);
            return;
        }
        java.util.List<Profiles.Profile> profiles =
                Store.loadProfiles(this);
        for (Profiles.Profile pr : profiles) {
            if (pr.id.equals(account.profileId)) {
                pr.sandbox = account.sandboxConfig();
                pr.proxyPasswordEnc = account.proxyPasswordEnc;
            }
        }
        Store.saveProfiles(this, profiles);
        // Keep account row (profile/override flags) current too,
        // without persisting profile values as a private config:
        // reload stored own fields before saving the account.
        Store.Account stored = Store.loadAccount(this, account.slot);
        account.proxyPasswordEnc = stored.proxyPasswordEnc;
    }

    private void moveToProfileDialog(final Store.Account account) {
        java.util.List<Profiles.Profile> profiles =
                Store.loadProfiles(this);
        String[] names = new String[profiles.size()];
        int[] icons = new int[profiles.size()];
        int current = 0;
        for (int i = 0; i < profiles.size(); i++) {
            names[i] = profiles.get(i).name;
            icons[i] = R.drawable.ic_users;
            if (profiles.get(i).id.equals(account.profileId)) {
                current = i;
            }
        }
        Ui.choiceSheet(this, R.drawable.ic_users,
                "Chuyển sang hồ sơ", names, icons, current, which -> {
                    account.profileId = profiles.get(which).id;
                    save(account);
                    rebuild();
                    Toast.makeText(this, "Đã chuyển sang hồ sơ "
                            + profiles.get(which).name,
                            Toast.LENGTH_SHORT).show();
                });
    }

    private void rebuild() {
        if (content == null) return;
        content.removeAllViews();
        Store.Account account = Store.loadAccount(this, slot);
        refreshHeaderAvatar(account);
        if (titleView != null) {
            titleView.setText(mode == MODE_JOBS ? "Lịch gửi việc"
                    : mode == MODE_LOG ? "Nhật ký" : account.displayName());
        }
        if (mode == MODE_JOBS) {
            buildJobs(account);
        } else if (mode == MODE_LOG) {
            buildLog();
        } else {
            buildMain(account);
        }
    }

    // ---------- main settings ----------

    private void buildMain(final Store.Account account) {
        content.addView(Ui.groupTitle(this, R.drawable.ic_user, "Hồ sơ"));
        LinearLayout profile = Ui.card(this);
        profile.addView(Ui.menuRow(this, R.drawable.ic_edit, "Đổi tên",
                account.displayName(), v -> renameDialog(account)));
        profile.addView(Ui.divider(this));
        profile.addView(Ui.row(this, R.drawable.ic_camera, "Ảnh đại diện",
                null,
                Ui.valueChevron(this, Store.hasAvatar(this, slot) ? "Đã đặt" : ""),
                v -> avatarDialog(account)));
        profile.addView(Ui.divider(this));
        profile.addView(Ui.menuRow(this, R.drawable.ic_note, "Ghi chú",
                account.hasNote() ? account.note.trim().split("\n")[0] : null,
                v -> noteDialog(account)));
        profile.addView(Ui.divider(this));
        profile.addView(Ui.menuRow(this, R.drawable.ic_copy,
                "Sao chép cài đặt sang…", null, v -> cloneDialog(account)));
        content.addView(profile);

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
        display.addView(Ui.menuRow(this, R.drawable.ic_palette, "Đổi màu",
                null, v -> colorDialog(account)));
        display.addView(Ui.divider(this));
        display.addView(Ui.row(this, R.drawable.ic_star, "Ưu tiên lên đầu",
                null,
                Ui.toggle(this, account.pinned, v -> {
                    account.pinned = v;
                    save(account);
                }), null));
        content.addView(display);

        content.addView(Ui.groupTitle(this, R.drawable.ic_zap, "Tự động"));
        LinearLayout auto = Ui.card(this);
        auto.addView(Ui.row(this, R.drawable.ic_download, "Tự tải file",
                null,
                Ui.toggle(this, account.autoDownload, v -> {
                    account.autoDownload = v;
                    save(account);
                }), null));
        auto.addView(Ui.divider(this));
        auto.addView(Ui.row(this, R.drawable.ic_file, "Loại file", null,
                Ui.valueChevron(this, dlTypesLabel(account)),
                v -> dlTypesDialog(account)));
        auto.addView(Ui.divider(this));
        auto.addView(Ui.row(this, R.drawable.ic_check_circle, "Tự duyệt ngầm",
                account.approveMode == 0 ? "Đang tắt (mặc định)"
                        : "Đang bật · " + approveLabel(account.approveMode),
                Ui.valueChevron(this, approveLabel(account.approveMode)),
                v -> approveDialog(account)));
        auto.addView(Ui.divider(this));
        auto.addView(Ui.row(this, R.drawable.ic_eye, "Ẩn hộp khi duyệt",
                "Ẩn hộp thoại trước khi bấm duyệt",
                Ui.toggle(this, account.silentApprove, v -> {
                    account.silentApprove = v;
                    save(account);
                }), null));
        auto.addView(Ui.divider(this));
        auto.addView(Ui.row(this, R.drawable.ic_power, "Chạy nền", null,
                Ui.toggle(this, account.keepAlive,
                        v -> onKeepAliveToggle(account, v)), null));
        content.addView(auto);

        buildSandboxSection(account);

        content.addView(Ui.groupTitle(this, R.drawable.ic_calendar, "Lịch"));
        LinearLayout sched = Ui.card(this);
        int jobCount = Jobs.forSlot(this, slot).size();
        sched.addView(Ui.row(this, R.drawable.ic_calendar,
                "Lịch gửi việc", null,
                Ui.valueChevron(this, jobCount == 0 ? "" : jobCount + " việc"),
                v -> { mode = MODE_JOBS; rebuild(); }));
        sched.addView(Ui.divider(this));
        boolean exact = Build.VERSION.SDK_INT < 31 || Scheduler.canExact(this);
        sched.addView(Ui.row(this, R.drawable.ic_bell, "Báo thức chính xác",
                null,
                Ui.valueChevron(this, exact ? "Đã cấp" : "Chưa cấp"),
                v -> { if (!exact) openExactAlarmSettings(); }));
        sched.addView(Ui.divider(this));
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean batteryOk = pm != null
                && pm.isIgnoringBatteryOptimizations(getPackageName());
        sched.addView(Ui.row(this, R.drawable.ic_battery, "Tối ưu pin",
                null,
                Ui.valueChevron(this, batteryOk ? "Đã tắt" : "Đang bật"),
                v -> { if (!batteryOk) openBatterySettings(); }));
        content.addView(sched);

        content.addView(Ui.groupTitle(this, R.drawable.ic_folder, "Dữ liệu"));
        LinearLayout data = Ui.card(this);
        data.addView(Ui.menuRow(this, R.drawable.ic_list, "Nhật ký",
                null, v -> { mode = MODE_LOG; rebuild(); }));
        data.addView(Ui.divider(this));
        data.addView(Ui.menuRow(this, R.drawable.ic_save, "Sao lưu",
                null, v -> openMain("backup")));
        data.addView(Ui.divider(this));
        data.addView(Ui.menuRow(this, R.drawable.ic_restore, "Khôi phục",
                null, v -> openMain("restore")));
        content.addView(data);
    }


    // ---------- danh tính & sandbox (1.9.12, per account) ----------

    private void buildSandboxSection(final Store.Account account) {
        // Show the EFFECTIVE config; edits save via saveSandbox
        // (profile when Theo hồ sơ, account when Riêng).
        Sandbox.Config cfg = Store.effectiveSandbox(this, account);
        AccountActivity.applyConfigToAccount(account, cfg);
        account.proxyPasswordEnc = Store.profileOf(this, account)
                .proxyPasswordEnc;
        if (account.sandboxOverride) {
            account.proxyPasswordEnc = Store.loadAccount(this, slot)
                    .proxyPasswordEnc;
        }
        content.addView(Ui.groupTitle(this, R.drawable.ic_shield,
                "Danh tính & sandbox"));
        LinearLayout card = Ui.card(this);
        card.addView(Ui.row(this, R.drawable.ic_users, "Hồ sơ",
                Store.profileOf(this, account).name
                        + " · chạm để chuyển tài khoản sang hồ sơ khác",
                Ui.valueChevron(this,
                        Store.profileOf(this, account).name),
                v -> moveToProfileDialog(account)));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_shield,
                "Sandbox riêng cho tài khoản này",
                account.sandboxOverride
                        ? "Riêng · không theo hồ sơ"
                        : "Theo hồ sơ · dùng chung với hồ sơ "
                                + Store.profileOf(this, account).name,
                Ui.toggle(this, account.sandboxOverride, v -> {
                    // Toggling keeps the current effective values:
                    // Riêng forks them, Theo hồ sơ inherits again.
                    account.sandboxOverride = v;
                    save(account);
                    rebuild();
                }), null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_globe,
                "Danh tính trình duyệt",
                Sandbox.uaLabel(account.sandboxUaPreset)
                        + " · riêng tài khoản này, áp dụng lần tải trang tới",
                Ui.valueChevron(this,
                        Sandbox.uaLabel(account.sandboxUaPreset)),
                v -> uaPresetDialog(account)));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_window, "Trang máy tính",
                "UA máy tính + khung nhìn rộng",
                Ui.toggle(this, account.desktopSite, v -> {
                    account.desktopSite = v;
                    saveSandbox(account);
                    toastSandboxApply();
                }), null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_lock, "Bật proxy",
                Sandbox.proxySummary(cfg),
                Ui.toggle(this, account.proxyEnabled, v -> {
                    if (v) {
                        Sandbox.Config check = account.sandboxConfig();
                        check.proxyEnabled = true;
                        String err = Sandbox.validateProxy(check);
                        if (err != null) {
                            Toast.makeText(this, err + " — đặt proxy trước",
                                    Toast.LENGTH_LONG).show();
                            rebuild();
                            return;
                        }
                    }
                    account.proxyEnabled = v;
                    saveSandbox(account);
                    rebuild();
                }), null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_settings, "Cấu hình proxy",
                Sandbox.proxySummary(cfg) + " · mật khẩu mã hoá trên máy",
                Ui.valueChevron(this, Sandbox.proxyTypeLabel(account.proxyType)),
                v -> proxyDialog(account)));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_eye,
                "Chặn cookie bên thứ ba",
                "Có thể làm lỗi đăng nhập Google/Facebook nhúng",
                Ui.toggle(this, account.blockThirdPartyCookies, v -> {
                    account.blockThirdPartyCookies = v;
                    saveSandbox(account);
                }), null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_shield,
                "Do Not Track / GPC",
                "Gửi tín hiệu DNT + Sec-GPC, trang có thể không tuân theo",
                Ui.toggle(this, account.doNotTrack, v -> {
                    account.doNotTrack = v;
                    saveSandbox(account);
                }), null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_clock, "Múi giờ trang web",
                "Chỉ đổi phía JavaScript (Intl), IP/vị trí thật không đổi",
                Ui.valueChevron(this,
                        Sandbox.timezoneLabel(account.sandboxTimezone)),
                v -> timezoneDialog(account)));
        card.addView(Ui.divider(this));
        long blocked = Store.loadState(this, slot).blockedCount;
        card.addView(Ui.row(this, R.drawable.ic_shield,
                "Chặn quảng cáo / theo dõi",
                "EasyList tích hợp · @@ ngoại lệ · ## ẩn phần tử"
                        + " · không chặn trang chính/đăng nhập",
                Ui.toggle(this, account.adBlock, v -> {
                    account.adBlock = v;
                    saveSandbox(account);
                }), null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_eye,
                "Trang không chặn (allowlist)",
                account.adBlockAllowlist == null
                        || account.adBlockAllowlist.isEmpty()
                        ? "Chưa có · ví dụ: example.com, news.vn"
                        : account.adBlockAllowlist,
                Ui.valueChevron(this, null),
                v -> adBlockAllowlistDialog(account)));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_refresh,
                "Danh sách chặn bổ sung (URL)",
                account.adBlockUpdateUrl == null
                        || account.adBlockUpdateUrl.isEmpty()
                        ? "Tuỳ chọn · EasyList https, chạm để đặt/cập nhật"
                        : account.adBlockUpdateUrl,
                Ui.valueChevron(this, null),
                v -> adBlockUpdateDialog(account)));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_list, "Đã chặn",
                "Cộng dồn cho tài khoản này · chạm để đặt lại",
                Ui.valueChevron(this, String.valueOf(blocked)),
                v -> resetBlockedDialog(blocked)));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_moon, "Trang tối",
                "Đảo màu trang, ảnh giữ nguyên màu",
                Ui.toggle(this, account.darkPages, v -> {
                    account.darkPages = v;
                    saveSandbox(account);
                }), null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_image, "Tắt ảnh",
                "Không tải ảnh mạng cho tài khoản này",
                Ui.toggle(this, account.noImages, v -> {
                    account.noImages = v;
                    saveSandbox(account);
                }), null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_copy, "Mở khoá sao chép",
                "Cho chọn và sao chép chữ trên trang",
                Ui.toggle(this, account.unlockCopy, v -> {
                    account.unlockCopy = v;
                    saveSandbox(account);
                }), null));
        content.addView(card);

        // Honest Android limits, stated where the toggles live.
        TextView note = Ui.secondaryLabel(this,
                SandboxProxy.statusNote()
                        + " Mỗi tài khoản đã tách riêng tiến trình + hồ sơ"
                        + " WebView (cookie/lưu trữ riêng) — đó là ranh giới"
                        + " sandbox; proxy áp theo tiến trình nên riêng"
                        + " từng tài khoản."
                        + " WebView Android không có API tắt WebRTC nên"
                        + " không có nút tắt WebRTC thật ở đây."
                        + " Mật khẩu proxy mã hoá bằng khoá trên máy này;"
                        + " khôi phục sao lưu sang máy khác phải nhập lại.");
        note.setSingleLine(false);
        note.setEllipsize(null);
        note.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP),
                Ui.dp(this, Ui.SPACING_DP * 2),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
        content.addView(note);
    }

    private void toastSandboxApply() {
        Toast.makeText(this,
                "Đã lưu · áp dụng khi quay lại tài khoản / tải lại trang",
                Toast.LENGTH_SHORT).show();
    }

    private void uaPresetDialog(final Store.Account account) {
        int[] icons = new int[Sandbox.UA_LABELS.length];
        java.util.Arrays.fill(icons, R.drawable.ic_globe);
        Ui.choiceSheet(this, R.drawable.ic_globe, "Danh tính trình duyệt",
                Sandbox.UA_LABELS, icons,
                Sandbox.normalizeUaPreset(account.sandboxUaPreset),
                which -> {
                    account.sandboxUaPreset = which;
                    saveSandbox(account);
                    rebuild();
                    toastSandboxApply();
                });
    }

    private void proxyDialog(final Store.Account account) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        box.addView(Ui.fieldLabel(this, "Loại proxy"));
        RadioGroup typeGroup = new RadioGroup(this);
        typeGroup.setOrientation(LinearLayout.HORIZONTAL);
        String currentType = Sandbox.normalizeProxyType(account.proxyType);
        for (int i = 0; i < Sandbox.PROXY_TYPES.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(Sandbox.PROXY_TYPE_LABELS[i]);
            rb.setTextColor(Ui.text(this));
            rb.setTextSize(Ui.ROW_TEXT_SP);
            rb.setMinimumHeight(Ui.dp(this, Ui.RADIO_TOUCH_MIN_DP));
            rb.setTypeface(Ui.font(this, false));
            rb.setId(i + 1);
            rb.setChecked(Sandbox.PROXY_TYPES[i].equals(currentType));
            typeGroup.addView(rb);
        }
        box.addView(typeGroup);

        box.addView(Ui.fieldLabel(this, "Máy chủ (tên miền hoặc IP)"));
        final EditText hostInput = new EditText(this);
        hostInput.setHint("proxy.example.com");
        hostInput.setText(account.proxyHost == null ? "" : account.proxyHost);
        hostInput.setSingleLine(true);
        hostInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI);
        Ui.styleInput(this, hostInput);
        box.addView(hostInput);

        box.addView(Ui.fieldLabel(this, "Cổng"));
        final EditText portInput = new EditText(this);
        portInput.setHint("8080");
        portInput.setText(account.proxyPort > 0
                ? String.valueOf(account.proxyPort) : "");
        portInput.setSingleLine(true);
        portInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        Ui.styleInput(this, portInput);
        box.addView(portInput);

        box.addView(Ui.fieldLabel(this, "Tên đăng nhập (nếu có)"));
        final EditText userInput = new EditText(this);
        userInput.setHint("Tên đăng nhập proxy");
        userInput.setText(account.proxyUser == null ? "" : account.proxyUser);
        userInput.setSingleLine(true);
        Ui.styleInput(this, userInput);
        box.addView(userInput);

        box.addView(Ui.fieldLabel(this, "Mật khẩu (nếu có, mã hoá trên máy)"));
        final EditText passInput = new EditText(this);
        passInput.setHint("Mật khẩu proxy");
        passInput.setText(account.proxyPassword == null
                ? "" : account.proxyPassword);
        passInput.setSingleLine(true);
        passInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Ui.styleInput(this, passInput);
        box.addView(passInput);

        TextView note = Ui.secondaryLabel(this, SandboxProxy.statusNote()
                + " ProxyController không có API tên/mật khẩu; thông tin"
                + " đăng nhập chỉ dùng khi proxy hỏi xác thực đúng máy chủ.");
        note.setSingleLine(false);
        note.setEllipsize(null);
        note.setPadding(0, Ui.dp(this, Ui.SPACING_DP * 2), 0, 0);
        box.addView(note);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        final android.app.AlertDialog[] holder =
                new android.app.AlertDialog[1];
        holder[0] = Ui.sheet(this, R.drawable.ic_lock,
                "Cấu hình proxy · " + account.displayName(), null, scroll,
                java.util.Arrays.asList(
                        Ui.cancelAction(),
                        new Ui.Action(R.drawable.ic_check, "Lưu proxy",
                                true, false, false, () -> {
                            int typeIndex = typeGroup
                                    .getCheckedRadioButtonId() - 1;
                            String type = typeIndex >= 0
                                    && typeIndex < Sandbox.PROXY_TYPES.length
                                    ? Sandbox.PROXY_TYPES[typeIndex] : "http";
                            String host = hostInput.getText().toString().trim();
                            String portText = portInput.getText().toString().trim();
                            int port = Sandbox.parsePort(portText);
                            String user = userInput.getText().toString().trim();
                            String pass = passInput.getText().toString();
                            if (!portText.isEmpty() && port == 0) {
                                Toast.makeText(this,
                                        "Cổng proxy phải từ 1 đến 65535",
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                            String err = Sandbox.validateProxy(
                                    account.proxyEnabled, type, host, port,
                                    user, pass);
                            if (err != null) {
                                Toast.makeText(this, err,
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                            if (!pass.isEmpty()
                                    && !pass.equals(account.proxyPassword)
                                    && !SandboxSecrets.canEncrypt()) {
                                Toast.makeText(this,
                                        "Máy này không mã hoá được mật khẩu"
                                                + " nên chưa lưu",
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                            account.proxyType = type;
                            account.proxyHost = host;
                            account.proxyPort = port;
                            account.proxyUser = user;
                            if (!pass.equals(account.proxyPassword)) {
                                account.proxyPassword = pass;
                                account.proxyPasswordEnc = "";
                            }
                            saveSandbox(account);
                            if (holder[0] != null) holder[0].dismiss();
                            rebuild();
                            toastSandboxApply();
                        })));
    }

    private void timezoneDialog(final Store.Account account) {
        String[] labels = new String[Sandbox.TIMEZONE_CHOICES.length + 1];
        int[] icons = new int[labels.length];
        int selected = -1;
        for (int i = 0; i < Sandbox.TIMEZONE_CHOICES.length; i++) {
            String tz = Sandbox.TIMEZONE_CHOICES[i];
            labels[i] = tz.isEmpty() ? "Theo máy (tắt)" : tz;
            icons[i] = R.drawable.ic_clock;
            if (tz.equals(account.sandboxTimezone == null
                    ? "" : account.sandboxTimezone)) {
                selected = i;
            }
        }
        labels[labels.length - 1] = "Tuỳ chỉnh…";
        icons[icons.length - 1] = R.drawable.ic_edit;
        Ui.choiceSheet(this, R.drawable.ic_clock, "Múi giờ trang web",
                labels, icons, selected, which -> {
                    if (which == labels.length - 1) {
                        customTimezoneDialog(account);
                        return;
                    }
                    account.sandboxTimezone = Sandbox.TIMEZONE_CHOICES[which];
                    saveSandbox(account);
                    rebuild();
                    toastSandboxApply();
                });
    }

    private void customTimezoneDialog(final Store.Account account) {
        final EditText input = new EditText(this);
        input.setHint("Ví dụ: Asia/Ho_Chi_Minh");
        input.setText(account.sandboxTimezone == null
                ? "" : account.sandboxTimezone);
        input.setSingleLine(true);
        Ui.styleInput(this, input);
        Ui.sheet(this, R.drawable.ic_clock, "Múi giờ tuỳ chỉnh", null,
                dialogBox(Ui.fieldLabel(this, "Tên múi giờ IANA"), input),
                java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_check, "Lưu múi giờ", () -> {
                            String tz = input.getText().toString().trim();
                            if (tz.isEmpty() || !Sandbox.isValidTimezone(tz)) {
                                Toast.makeText(this,
                                        "Múi giờ không hợp lệ (dạng"
                                                + " Asia/Ho_Chi_Minh)",
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                            account.sandboxTimezone = tz;
                            saveSandbox(account);
                            rebuild();
                            toastSandboxApply();
                        })));
    }

    private void adBlockAllowlistDialog(final Store.Account account) {
        final EditText input = new EditText(this);
        input.setHint("example.com, news.vn");
        input.setText(account.adBlockAllowlist == null ? ""
                : account.adBlockAllowlist);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI);
        Ui.styleInput(this, input);
        TextView note = Ui.secondaryLabel(this,
                "Trên các trang này chặn quảng cáo tắt hẳn. "
                        + "Trang chính (first-party) luôn được miễn "
                        + "trừ để không vỡ đăng nhập.");
        note.setSingleLine(false);
        note.setEllipsize(null);
        Ui.sheet(this, R.drawable.ic_eye, "Trang không chặn", null,
                dialogBox(note, input), java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_check, "Lưu", () -> {
                            account.adBlockAllowlist =
                                    input.getText().toString().trim();
                            saveSandbox(account);
                            rebuild();
                            toastSandboxApply();
                        })));
    }

    private void adBlockUpdateDialog(final Store.Account account) {
        final EditText input = new EditText(this);
        input.setHint("https://…/easylist.txt");
        input.setText(account.adBlockUpdateUrl == null ? ""
                : account.adBlockUpdateUrl);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI);
        Ui.styleInput(this, input);
        TextView note = Ui.secondaryLabel(this,
                "Chỉ tải khi bạn bấm Cập nhật (không chạy nền). "
                        + "Danh sách EasyList-style: ||miền^, @@ngoại "
                        + "lệ, ##ẩn phần tử. Tối đa 8 MB.");
        note.setSingleLine(false);
        note.setEllipsize(null);
        final android.app.AlertDialog[] holder =
                new android.app.AlertDialog[1];
        holder[0] = Ui.sheet(this, R.drawable.ic_refresh,
                "Danh sách chặn bổ sung", null,
                dialogBox(note, input), java.util.Arrays.asList(
                        Ui.cancelAction(),
                        new Ui.Action(R.drawable.ic_trash,
                                "Xoá danh sách đã tải", false, true,
                                false, () -> {
                            Store.saveAdBlockRules(this, "");
                            holder[0].dismiss();
                            Toast.makeText(this,
                                    "Đã xoá danh sách bổ sung",
                                    Toast.LENGTH_SHORT).show();
                        }),
                        Ui.primary(R.drawable.ic_download,
                                "Lưu + cập nhật ngay", () -> {
                            String url = input.getText().toString()
                                    .trim();
                            if (!url.isEmpty()
                                    && !AdBlock.validUpdateUrl(url)) {
                                Toast.makeText(this,
                                        "URL phải là https hợp lệ",
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                            account.adBlockUpdateUrl = url;
                            saveSandbox(account);
                            holder[0].dismiss();
                            if (!url.isEmpty()) fetchAdBlockList(url);
                            rebuild();
                        })));
    }

    /** One-shot fetch on user tap only; never background. */
    private void fetchAdBlockList(String url) {
        Toast.makeText(this, "Đang tải danh sách chặn…",
                Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String msg;
            try {
                java.net.HttpURLConnection c =
                        (java.net.HttpURLConnection) new java.net.URL(
                                url).openConnection();
                c.setConnectTimeout(20000);
                c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(true);
                int status = c.getResponseCode();
                if (status >= 400) {
                    throw new Exception("HTTP " + status);
                }
                java.io.ByteArrayOutputStream bos =
                        new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[64 * 1024];
                    int r;
                    while ((r = in.read(buf)) >= 0) {
                        if (r == 0) continue;
                        bos.write(buf, 0, r);
                        if (bos.size() > 8 * 1024 * 1024) {
                            throw new Exception(
                                    "Danh sách quá 8 MB");
                        }
                    }
                }
                String text = new String(bos.toByteArray(),
                        java.nio.charset.StandardCharsets.UTF_8);
                AdBlock.Rules rules = AdBlock.parse(text);
                if (!Store.saveAdBlockRules(this, text)) {
                    throw new Exception("Không lưu được danh sách");
                }
                msg = "Đã cập nhật danh sách: "
                        + rules.networkCount() + " luật mạng, "
                        + rules.cosmeticCount() + " luật ẩn, "
                        + rules.skipped + " dòng bỏ qua";
            } catch (Exception e) {
                msg = "Chưa cập nhật được danh sách: "
                        + e.getMessage();
            }
            final String m = msg;
            runOnUiThread(() -> Toast.makeText(this, m,
                    Toast.LENGTH_LONG).show());
        }, "museleha-adblock-update").start();
    }

    private void resetBlockedDialog(long blocked) {
        Ui.sheet(this, R.drawable.ic_list, "Đã chặn " + blocked + " yêu cầu",
                "Đặt lại bộ đếm chặn quảng cáo/theo dõi của tài khoản này?",
                null, java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_refresh, "Đặt lại bộ đếm",
                                () -> {
                                    Store.resetBlocked(this, slot);
                                    rebuild();
                                })));
    }

    /** Backup/restore run in MainActivity (main process). */
    private void openMain(String action) {
        Store.touchInternalNav(this);
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra(MainActivity.EXTRA_ACTION, action);
        i.putExtra(MainActivity.EXTRA_SLOT, slot);
        i.putExtra(MainActivity.EXTRA_RETURN_SLOT, slot);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    private LinearLayout dialogBox(View... views) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (View view : views) box.addView(view);
        return box;
    }

    private void renameDialog(final Store.Account account) {
        final EditText input = new EditText(this);
        input.setHint("Tên tài khoản");
        input.setText(account.name);
        input.setSingleLine(true);
        input.setSelection(input.getText().length());
        Ui.styleInput(this, input);
        Ui.sheet(this, R.drawable.ic_edit, "Đổi tên tài khoản", null,
                dialogBox(Ui.fieldLabel(this, "Tên tài khoản"), input),
                java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_check, "Lưu tên", () -> {
                            String name = input.getText().toString().trim();
                            if (!name.isEmpty()) {
                                account.name = name;
                                save(account);
                                rebuild();
                            }
                        })));
    }

    private void noteDialog(final Store.Account account) {
        final EditText input = new EditText(this);
        input.setHint("Ghi chú cho tài khoản này");
        input.setText(account.note == null ? "" : account.note);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(4);
        input.setGravity(Gravity.TOP);
        Ui.styleInput(this, input);
        Ui.sheet(this, R.drawable.ic_note,
                "Ghi chú · " + account.displayName(), null,
                dialogBox(Ui.fieldLabel(this, "Ghi chú"), input),
                java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_check, "Lưu ghi chú", () -> {
                            account.note = input.getText().toString();
                            save(account);
                            rebuild();
                        })));
    }

    private void colorDialog(final Store.Account account) {
        int[] icons = new int[Store.PALETTE_NAMES.length];
        java.util.Arrays.fill(icons, R.drawable.ic_palette);
        Ui.choiceSheet(this, R.drawable.ic_palette, "Đổi màu tài khoản",
                Store.PALETTE_NAMES, icons, -1, which -> {
                    account.color = Store.PALETTE[which];
                    save(account);
                    rebuild();
                });
    }

    private void avatarDialog(final Store.Account account) {
        boolean has = Store.hasAvatar(this, slot);
        String[] items = has
                ? new String[]{"Chọn ảnh từ máy", "Xoá ảnh (dùng màu + chữ cái)"}
                : new String[]{"Chọn ảnh từ máy"};
        int[] icons = has
                ? new int[]{R.drawable.ic_image, R.drawable.ic_trash}
                : new int[]{R.drawable.ic_image};
        Ui.choiceSheet(this, R.drawable.ic_camera, "Ảnh đại diện",
                items, icons, -1, which -> {
                    if (which == 0) {
                        pickAvatar();
                    } else {
                        Store.avatarFile(this, slot).delete();
                        Toast.makeText(this, "Đã xoá ảnh đại diện",
                                Toast.LENGTH_SHORT).show();
                        rebuild();
                    }
                });
    }

    private void pickAvatar() {
        Store.touchInternalNav(this);
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_AVATAR);
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được trình chọn ảnh",
                    Toast.LENGTH_SHORT).show();
        }
    }

    /** Centre-crop square, resize 256px, JPEG-compress into avatars/. */
    private void saveAvatarPhoto(final Uri uri) {
        new Thread(() -> {
            boolean ok = false;
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new Exception("no stream");
                android.graphics.Bitmap src =
                        android.graphics.BitmapFactory.decodeStream(in);
                if (src == null) throw new Exception("not an image");
                int side = Math.min(src.getWidth(), src.getHeight());
                android.graphics.Bitmap square = android.graphics.Bitmap.createBitmap(
                        src, (src.getWidth() - side) / 2,
                        (src.getHeight() - side) / 2, side, side);
                android.graphics.Bitmap scaled = android.graphics.Bitmap
                        .createScaledBitmap(square, 256, 256, true);
                java.io.File dest = Store.avatarFile(this, slot);
                dest.getParentFile().mkdirs();
                try (java.io.FileOutputStream out =
                             new java.io.FileOutputStream(dest)) {
                    ok = scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG,
                            85, out);
                }
            } catch (Exception ignored) {
            }
            final boolean done = ok;
            runOnUiThread(() -> {
                Toast.makeText(this, done ? "Đã đặt ảnh đại diện"
                        : "Không đọc được ảnh này", Toast.LENGTH_SHORT).show();
                rebuild();
            });
        }).start();
    }

    /** Copy automation settings and/or schedule templates to another account. */
    private void cloneDialog(final Store.Account source) {
        java.util.List<Store.Account> targets = new java.util.ArrayList<>();
        for (Store.Account a : Store.loadAccounts(this)) {
            if (a.used() && a.slot != slot) targets.add(a);
        }
        if (targets.isEmpty()) {
            Toast.makeText(this, "Chưa có tài khoản đích", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[targets.size()];
        int[] icons = new int[targets.size()];
        for (int i = 0; i < targets.size(); i++) {
            names[i] = targets.get(i).displayName();
            icons[i] = R.drawable.ic_user;
        }
        Ui.choiceSheet(this, R.drawable.ic_copy, "Sao chép sang tài khoản",
                names, icons, -1,
                which -> cloneOptionsDialog(source, targets.get(which)));
    }

    private void cloneOptionsDialog(final Store.Account source,
                                    final Store.Account target) {
        String[] labels = {"Cài đặt tự động (tải file, duyệt, chạy nền)",
                "Lịch gửi việc (kèm file đính kèm)"};
        int[] icons = {R.drawable.ic_zap, R.drawable.ic_calendar};
        boolean[] checked = {true, true};
        LinearLayout box = Ui.groupedCard(this);
        box.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            if (i > 0) box.addView(Ui.divider(this));
            box.addView(Ui.row(this, icons[i], labels[i], null,
                    Ui.toggle(this, checked[i], v -> checked[index] = v),
                    null));
        }
        Ui.sheet(this, R.drawable.ic_copy,
                source.displayName() + " → " + target.displayName(),
                null, box, java.util.Arrays.asList(
                        Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_copy, "Sao chép", () -> {
                            if (!checked[0] && !checked[1]) return;
                            if (checked[0]) {
                                target.autoDownload = source.autoDownload;
                                target.dlTypes = source.dlTypes;
                                target.dlOnlyNew = source.dlOnlyNew;
                                target.approveMode = source.approveMode;
                                target.silentApprove = source.silentApprove;
                                target.keepAlive = source.keepAlive;
                                // Sandbox identity/privacy copies too,
                                // but never the proxy password.
                                target.sandboxUaPreset = source.sandboxUaPreset;
                                target.desktopSite = source.desktopSite;
                                target.proxyEnabled = source.proxyEnabled;
                                target.proxyType = source.proxyType;
                                target.proxyHost = source.proxyHost;
                                target.proxyPort = source.proxyPort;
                                target.proxyUser = source.proxyUser;
                                target.proxyPassword = "";
                                target.proxyPasswordEnc = "";
                                target.blockThirdPartyCookies =
                                        source.blockThirdPartyCookies;
                                target.doNotTrack = source.doNotTrack;
                                target.sandboxTimezone = source.sandboxTimezone;
                                target.adBlock = source.adBlock;
                                target.adBlockAllowlist =
                                        source.adBlockAllowlist;
                                target.adBlockUpdateUrl =
                                        source.adBlockUpdateUrl;
                                target.darkPages = source.darkPages;
                                target.noImages = source.noImages;
                                target.unlockCopy = source.unlockCopy;
                                target.sandboxOverride = true;
                                save(target);
                                if (target.keepAlive) {
                                    Scheduler.startKeepAlive(this, target.slot);
                                } else {
                                    Scheduler.stopKeepAlive(this, target.slot);
                                }
                            }
                            int jobs = checked[1]
                                    ? Jobs.cloneForSlot(this, slot, target.slot) : 0;
                            Toast.makeText(this, "Đã sao chép sang "
                                    + target.displayName()
                                    + (checked[1] ? " · " + jobs + " lịch" : ""),
                                    Toast.LENGTH_LONG).show();
                        })));
    }

    private String dlTypesLabel(Store.Account account) {
        if (account.dlTypes == 15) return "Tất cả";
        if (account.dlTypes == 0) return "Không";
        StringBuilder sb = new StringBuilder();
        if ((account.dlTypes & Downloader.TYPE_DOC) != 0) sb.append("Tài liệu ");
        if ((account.dlTypes & Downloader.TYPE_IMAGE) != 0) sb.append("Ảnh ");
        if ((account.dlTypes & Downloader.TYPE_VIDEO) != 0) sb.append("Video ");
        if ((account.dlTypes & Downloader.TYPE_AUDIO) != 0) sb.append("Âm thanh");
        return sb.toString().trim();
    }

    private void dlTypesDialog(final Store.Account account) {
        String[] labels = {"Tài liệu", "Ảnh", "Video", "Âm thanh", "Chỉ file mới"};
        int[] icons = {R.drawable.ic_file, R.drawable.ic_image,
                R.drawable.ic_play, R.drawable.ic_bell, R.drawable.ic_check};
        int[] bits = {Downloader.TYPE_DOC, Downloader.TYPE_IMAGE,
                Downloader.TYPE_VIDEO, Downloader.TYPE_AUDIO, 0};
        boolean[] checked = new boolean[5];
        for (int i = 0; i < 4; i++) checked[i] = (account.dlTypes & bits[i]) != 0;
        checked[4] = account.dlOnlyNew;
        LinearLayout box = Ui.groupedCard(this);
        box.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            if (i > 0) box.addView(Ui.divider(this));
            box.addView(Ui.row(this, icons[i], labels[i], null,
                    Ui.toggle(this, checked[i], v -> {
                        if (index == 4) {
                            account.dlOnlyNew = v;
                        } else if (v) {
                            account.dlTypes |= bits[index];
                        } else {
                            account.dlTypes &= ~bits[index];
                        }
                        save(account);
                    }), null));
        }
        Ui.sheet(this, R.drawable.ic_file, "Loại file tự tải", null, box,
                java.util.Collections.singletonList(
                        Ui.primary(R.drawable.ic_check, "Xong", this::rebuild)));
    }

    private String approveLabel(int mode) {
        switch (mode) {
            case 0: return "Tắt";
            case 2: return "Tất cả (trừ thanh toán/không hoàn tác)";
            default: return "Trừ thanh toán";
        }
    }

    private void approveDialog(final Store.Account account) {
        String[] labels = {"Tắt", "Trừ thanh toán",
                "Tất cả (trừ thanh toán/không hoàn tác)"};
        int[] icons = {R.drawable.ic_x, R.drawable.ic_shield,
                R.drawable.ic_check_circle};
        Ui.choiceSheet(this, R.drawable.ic_check_circle, "Tự duyệt ngầm",
                labels, icons, account.approveMode, which -> {
                    account.approveMode = which;
                    save(account);
                    rebuild();
                });
    }

    private void onKeepAliveToggle(final Store.Account account, boolean on) {
        if (on && Store.keepAliveCount(this) >= 3 && !account.keepAlive) {
            Ui.sheet(this, R.drawable.ic_battery,
                    "Đã có 3 tài khoản chạy nền",
                    "Bật thêm có thể hao pin, chậm máy.", null,
                    java.util.Arrays.asList(
                            new Ui.Action(R.drawable.ic_x, "Huỷ",
                                    false, false, this::rebuild),
                            Ui.primary(R.drawable.ic_power, "Vẫn bật chạy nền",
                                    () -> setKeepAlive(account, true))))
                    .setOnCancelListener(d -> rebuild());
        } else {
            setKeepAlive(account, on);
        }
    }

    private void setKeepAlive(Store.Account account, boolean on) {
        account.keepAlive = on;
        save(account);
        if (on) {
            boolean ok = Scheduler.startKeepAlive(this, slot);
            Toast.makeText(this, ok ? "Đã bật chạy nền" : "Không bật được chạy nền",
                    Toast.LENGTH_SHORT).show();
        } else {
            Scheduler.stopKeepAlive(this, slot);
            Toast.makeText(this, "Đã tắt chạy nền", Toast.LENGTH_SHORT).show();
        }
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

    // ---------- jobs ----------

    private void buildJobs(Store.Account account) {
        List<Jobs.Job> jobs = Jobs.forSlot(this, slot);
        content.addView(Ui.groupTitle(this, R.drawable.ic_calendar,
                account.displayName()));
        if (jobs.isEmpty()) {
            content.addView(Ui.emptyState(this, R.drawable.ic_calendar,
                    "Chưa có việc nào",
                    "Hẹn giờ để Muse tự gửi việc theo lịch.",
                    "Thêm việc", R.drawable.ic_plus,
                    v -> editJobDialog(null)));
        } else {
            LinearLayout card = Ui.card(this);
            for (int i = 0; i < jobs.size(); i++) {
                if (i > 0) card.addView(Ui.divider(this));
                card.addView(jobRow(jobs.get(i)));
            }
            content.addView(card);
            View add = Ui.iconLabelButton(this, R.drawable.ic_plus,
                    "Thêm việc", true, false, v -> editJobDialog(null));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP));
            lp.setMargins(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.PAGE_MARGIN_DP),
                    Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
            add.setLayoutParams(lp);
            content.addView(add);
        }
    }

    private View jobRow(final Jobs.Job job) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, Ui.SETTING_ROW_MIN_DP));
        row.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 2),
                Ui.dp(this, Ui.SPACING_DP * 2), Ui.dp(this, Ui.SPACING_DP * 2));
        row.setClickable(true);
        row.setClipToOutline(true);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setBackground(Ui.boundedRipple(this,
                android.graphics.Color.TRANSPARENT, 0));
        row.setOnClickListener(v -> editJobDialog(job));
        row.setOnLongClickListener(v -> {
            jobMenu(job);
            return true;
        });

        row.addView(Ui.iconTile(this, R.drawable.ic_calendar,
                Ui.accent(this), Ui.accentSoft(this)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView prompt = Ui.label(this, Scheduler.snippet(job.prompt), Ui.ROW_TEXT_SP,
                Ui.text(this), false);
        prompt.setSingleLine(true);
        prompt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(prompt);
        String when = job.enabled && job.nextRun > 0
                ? new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                        .format(new Date(job.nextRun))
                : job.timeLabel();
        String attach = job.attachments.isEmpty() ? ""
                : " · " + job.attachments.size() + " file";
        TextView meta = Ui.label(this,
                when + " · " + job.repeatLabel() + attach,
                Ui.SECONDARY_SP, Ui.muted(this), false);
        meta.setSingleLine(true);
        texts.addView(meta);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View send = Ui.iconButton(this, R.drawable.ic_send, "Gửi ngay",
                Ui.accent(this), v -> {
            boolean ok = Scheduler.startJobService(this, job,
                    System.currentTimeMillis(), false, true);
            Toast.makeText(this, ok ? "Đang gửi…" : "Không khởi động được",
                    Toast.LENGTH_SHORT).show();
        });
        row.addView(send);

        row.addView(Ui.toggle(this, job.enabled, checked -> {
            job.enabled = checked;
            if (checked) {
                job.nextRun = Jobs.computeNextRun(job, System.currentTimeMillis());
            }
            Jobs.upsert(this, job);
            Scheduler.schedule(this, job);
            rebuild();
        }));
        return row;
    }

    private void jobMenu(final Jobs.Job job) {
        String[] items = {"Gửi ngay", "Sửa việc", "Nhân bản", "Xoá việc"};
        int[] icons = {R.drawable.ic_send, R.drawable.ic_edit,
                R.drawable.ic_copy, R.drawable.ic_trash};
        Ui.choiceSheet(this, R.drawable.ic_calendar,
                Scheduler.snippet(job.prompt), items, icons, -1, which -> {
                    if (which == 0) {
                        Scheduler.startJobService(this, job,
                                System.currentTimeMillis(), false, true);
                    } else if (which == 1) {
                        editJobDialog(job);
                    } else if (which == 2) {
                        Jobs.Job copy = Jobs.duplicate(this, job);
                        Scheduler.schedule(this, copy);
                        Toast.makeText(this, "Đã nhân bản", Toast.LENGTH_SHORT).show();
                        rebuild();
                    } else {
                        Scheduler.cancel(this, job);
                        Jobs.delete(this, job.id);
                        rebuild();
                    }
                });
    }

    private java.util.List<Jobs.Attachment> stagedAttachments() {
        java.util.List<Jobs.Attachment> out = new java.util.ArrayList<>();
        if (editingJob != null) {
            for (Jobs.Attachment at : editingJob.attachments) {
                if (!pendingRemoved.contains(at)) out.add(at);
            }
        }
        out.addAll(pendingAdded);
        return out;
    }

    private void refreshAttachList() {
        if (attachBox == null) return;
        attachBox.removeAllViews();
        long total = 0;
        for (final Jobs.Attachment at : stagedAttachments()) {
            total += at.size;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(this, Ui.TOUCH_MIN_DP));
            row.setPadding(0, Ui.dp(this, Ui.SPACING_DP), 0, Ui.dp(this, Ui.SPACING_DP));
            if (at.isImage() && at.file(this).isFile()) {
                ImageView thumb = new ImageView(this);
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = 8;
                thumb.setImageBitmap(BitmapFactory.decodeFile(
                        at.file(this).getAbsolutePath(), opts));
                thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                        Ui.dp(this, Ui.ICON_BOX_DP), Ui.dp(this, Ui.ICON_BOX_DP));
                tp.setMargins(0, 0, Ui.dp(this, 12), 0);
                thumb.setLayoutParams(tp);
                row.addView(thumb);
            } else {
                row.addView(Ui.iconTile(this,
                        at.isImage() ? R.drawable.ic_image
                                : R.drawable.ic_file,
                        Ui.accent(this), Ui.accentSoft(this)));
            }
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView name = Ui.label(this, at.name, Ui.ROW_TEXT_SP, Ui.text(this), false);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            texts.addView(name);
            texts.addView(Ui.label(this, Backup.humanSize(at.size), Ui.SECONDARY_SP,
                    Ui.muted(this), false));
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            View remove = Ui.iconButton(this, R.drawable.ic_x, "Bỏ file",
                    Ui.danger(this), v -> {
                if (pendingAdded.remove(at)) {
                    at.file(this).delete();
                } else {
                    pendingRemoved.add(at);
                }
                refreshAttachList();
            });
            row.addView(remove);
            attachBox.addView(row);
        }
        if (attachTotal != null) {
            int count = stagedAttachments().size();
            attachTotal.setText(count == 0 ? "Chưa đính kèm file"
                    : count + " file · " + Backup.humanSize(total));
        }
    }

    private void pickAttachments() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(intent, REQ_ATTACH);
        } catch (Exception e) {
            Toast.makeText(this, "Không mở được trình chọn file",
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_AVATAR) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                saveAvatarPhoto(data.getData());
            }
            return;
        }
        if (requestCode != REQ_ATTACH || resultCode != RESULT_OK || data == null
                || editingJob == null) {
            return;
        }
        java.util.List<Uri> uris = new java.util.ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        final long jobId = editingJob.id;
        new Thread(() -> {
            int failed = 0;
            for (Uri uri : uris) {
                Jobs.Attachment at = Jobs.copyAttachment(this, jobId, uri);
                if (at != null) {
                    runOnUiThread(() -> {
                        pendingAdded.add(at);
                        refreshAttachList();
                    });
                } else {
                    failed++;
                }
            }
            if (failed > 0) {
                final int f = failed;
                runOnUiThread(() -> Toast.makeText(this,
                        "Không đọc được " + f + " file", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void editJobDialog(final Jobs.Job existing) {
        final Jobs.Job job = existing != null ? existing : new Jobs.Job();
        final boolean isNew = existing == null;
        if (isNew) {
            job.id = System.currentTimeMillis();
            job.slot = slot;
            job.createdAt = System.currentTimeMillis();
            job.repeat = Jobs.REPEAT_ONCE;
            java.util.Calendar tomorrow = java.util.Calendar.getInstance();
            tomorrow.add(java.util.Calendar.DAY_OF_YEAR, 1);
            job.dateMillis = tomorrow.getTimeInMillis();
        }
        editingJob = job;
        pendingAdded.clear();
        pendingRemoved.clear();

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        box.addView(Ui.fieldLabel(this, "Nội dung việc"));
        final EditText promptInput = new EditText(this);
        promptInput.setHint("Nội dung việc");
        promptInput.setText(job.prompt);
        promptInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        promptInput.setMinLines(2);
        promptInput.setGravity(Gravity.TOP);
        Ui.styleInput(this, promptInput);
        box.addView(promptInput);

        // Repeat mode first: it decides which pickers show.
        box.addView(Ui.fieldLabel(this, "Lặp lại"));
        RadioGroup repeatGroup = new RadioGroup(this);
        String[] repeatLabels = {"Đúng ngày giờ", "Hằng ngày", "Ngày trong tuần"};
        for (int i = 0; i < repeatLabels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(repeatLabels[i]);
            rb.setTextColor(Ui.text(this));
            rb.setTextSize(Ui.ROW_TEXT_SP);
            rb.setMinimumHeight(Ui.dp(this, Ui.RADIO_TOUCH_MIN_DP));
            rb.setTypeface(Ui.font(this, false));
            rb.setId(i + 1);
            rb.setChecked(job.repeat == i);
            repeatGroup.addView(rb);
        }
        box.addView(repeatGroup);

        final long[] dateMillis = {job.dateMillis > 0
                ? job.dateMillis : System.currentTimeMillis()};
        final View[] dateBtnHolder = new View[1];
        final View dateBtn = Ui.iconLabelButton(this, R.drawable.ic_calendar,
                "Ngày: " + new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                        .format(new Date(dateMillis[0])),
                false, false, v -> {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(dateMillis[0]);
            new DatePickerDialog(this, (view, year, month, day) -> {
                java.util.Calendar picked = java.util.Calendar.getInstance();
                picked.set(year, month, day, 0, 0, 0);
                picked.set(java.util.Calendar.MILLISECOND, 0);
                dateMillis[0] = picked.getTimeInMillis();
                Ui.setButtonLabel(dateBtnHolder[0], "Ngày: " + new SimpleDateFormat(
                        "dd/MM/yyyy", Locale.getDefault())
                        .format(new Date(dateMillis[0])));
            }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH),
                    c.get(java.util.Calendar.DAY_OF_MONTH)).show();
        });
        dateBtnHolder[0] = dateBtn;
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP));
        dateLp.setMargins(0, Ui.dp(this, Ui.SPACING_DP), 0, Ui.dp(this, Ui.SPACING_DP));
        dateBtn.setLayoutParams(dateLp);
        box.addView(dateBtn);

        final int[] hourMinute = {job.hour, job.minute};
        final View[] timeBtnHolder = new View[1];
        final View timeBtn = Ui.iconLabelButton(this, R.drawable.ic_clock,
                "Giờ: " + job.timeLabel(), false, false,
                v -> new TimePickerDialog(this,
                        (view, h, m) -> {
                            hourMinute[0] = h;
                            hourMinute[1] = m;
                            Ui.setButtonLabel(timeBtnHolder[0],
                                    String.format("Giờ: %02d:%02d", h, m));
                        }, hourMinute[0], hourMinute[1], true).show());
        timeBtnHolder[0] = timeBtn;
        LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP));
        timeLp.setMargins(0, Ui.dp(this, Ui.SPACING_DP), 0, Ui.dp(this, Ui.SPACING_DP));
        timeBtn.setLayoutParams(timeLp);
        box.addView(timeBtn);

        final CheckBox[] dayBoxes = new CheckBox[7];
        LinearLayout daysRow = new LinearLayout(this);
        daysRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] dayNames = {"T2", "T3", "T4", "T5", "T6", "T7", "CN"};
        for (int i = 0; i < 7; i++) {
            CheckBox cb = new CheckBox(this);
            cb.setText(dayNames[i]);
            cb.setTextColor(Ui.text(this));
            cb.setTextSize(Ui.FIELD_LABEL_SP);
            cb.setMinimumHeight(Ui.dp(this, Ui.TOUCH_MIN_DP));
            cb.setTypeface(Ui.font(this, false));
            cb.setChecked((job.daysMask & (1 << i)) != 0);
            dayBoxes[i] = cb;
            daysRow.addView(cb);
        }
        box.addView(daysRow);

        Runnable updatePickerVisibility = () -> {
            int repeat = repeatGroup.getCheckedRadioButtonId() - 1;
            dateBtn.setVisibility(repeat == Jobs.REPEAT_ONCE ? View.VISIBLE : View.GONE);
            daysRow.setVisibility(repeat == Jobs.REPEAT_WEEKLY ? View.VISIBLE : View.GONE);
        };
        repeatGroup.setOnCheckedChangeListener((g, id) -> updatePickerVisibility.run());
        updatePickerVisibility.run();

        box.addView(Ui.fieldLabel(this, "Gửi tới"));
        RadioGroup targetGroup = new RadioGroup(this);
        String[] targetLabels = {"Chat mới", "Chat theo liên kết", "Trang đang mở"};
        for (int i = 0; i < targetLabels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(targetLabels[i]);
            rb.setTextColor(Ui.text(this));
            rb.setTextSize(Ui.ROW_TEXT_SP);
            rb.setMinimumHeight(Ui.dp(this, Ui.RADIO_TOUCH_MIN_DP));
            rb.setTypeface(Ui.font(this, false));
            rb.setId(i + 1);
            rb.setChecked(job.targetType == i);
            targetGroup.addView(rb);
        }
        box.addView(targetGroup);

        box.addView(Ui.fieldLabel(this, "Liên kết chat"));
        final EditText urlInput = new EditText(this);
        urlInput.setHint("Liên kết chat (https://muse.ai/…)");
        urlInput.setText(job.targetUrl);
        urlInput.setSingleLine(true);
        Ui.styleInput(this, urlInput);
        box.addView(urlInput);

        box.addView(Ui.fieldLabel(this, "File đính kèm"));
        attachTotal = Ui.label(this, "", Ui.SECONDARY_SP, Ui.muted(this), false);
        box.addView(attachTotal);
        attachBox = new LinearLayout(this);
        attachBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(attachBox);
        View addFiles = Ui.iconLabelButton(this, R.drawable.ic_plus,
                "Thêm file/ảnh", false, false, v -> pickAttachments());
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP));
        addLp.setMargins(0, Ui.dp(this, Ui.SPACING_DP * 2), 0, 0);
        addFiles.setLayoutParams(addLp);
        box.addView(addFiles);
        refreshAttachList();

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);

        final android.app.AlertDialog[] holder =
                new android.app.AlertDialog[1];
        holder[0] = Ui.sheet(this, R.drawable.ic_calendar,
                isNew ? "Thêm việc" : "Sửa việc", null, scroll,
                java.util.Arrays.asList(
                        new Ui.Action(R.drawable.ic_x, "Huỷ",
                                false, false, false, () -> {
                            discardStagedAttachments(isNew);
                            if (holder[0] != null) holder[0].dismiss();
                        }),
                        new Ui.Action(R.drawable.ic_check, "Lưu việc",
                                true, false, false, () -> {
                String prompt = promptInput.getText().toString().trim();
                if (prompt.isEmpty() && stagedAttachments().isEmpty()) {
                    Toast.makeText(this, "Nhập nội dung việc hoặc thêm file",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                job.prompt = prompt;
                job.hour = hourMinute[0];
                job.minute = hourMinute[1];
                job.repeat = repeatGroup.getCheckedRadioButtonId() - 1;
                if (job.repeat < 0) job.repeat = Jobs.REPEAT_ONCE;
                job.dateMillis = dateMillis[0];
                int mask = 0;
                for (int i = 0; i < 7; i++) if (dayBoxes[i].isChecked()) mask |= (1 << i);
                job.daysMask = mask == 0 ? 0x7F : mask;
                job.targetType = targetGroup.getCheckedRadioButtonId() - 1;
                if (job.targetType < 0) job.targetType = Jobs.TARGET_NEW;
                job.targetUrl = urlInput.getText().toString().trim();
                job.enabled = true;
                job.nextRun = Jobs.computeNextRun(job, System.currentTimeMillis());
                if (job.nextRun <= 0) {
                    Toast.makeText(this, "Chọn ngày giờ trong tương lai",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                for (Jobs.Attachment at : pendingRemoved) at.file(this).delete();
                job.attachments.clear();
                job.attachments.addAll(stagedAttachments());
                pendingAdded.clear();
                pendingRemoved.clear();
                editingJob = null;
                Jobs.upsert(this, job);
                Scheduler.schedule(this, job);
                Toast.makeText(this, "Đã hẹn " + new SimpleDateFormat(
                        "dd/MM/yyyy HH:mm", Locale.getDefault())
                        .format(new Date(job.nextRun)), Toast.LENGTH_SHORT).show();
                if (holder[0] != null) holder[0].dismiss();
                rebuild();
                        })));
        holder[0].setOnCancelListener(d -> discardStagedAttachments(isNew));
    }

    private void discardStagedAttachments(boolean isNew) {
        for (Jobs.Attachment at : pendingAdded) at.file(this).delete();
        pendingAdded.clear();
        pendingRemoved.clear();
        if (isNew && editingJob != null) {
            Backup.deleteRecursively(Jobs.attachmentDir(this, editingJob.id));
        }
        editingJob = null;
    }

    // ---------- log ----------

    private void buildLog() {
        List<AutoLog.Entry> entries = AutoLog.load(this, slot);
        content.addView(Ui.groupTitle(this, R.drawable.ic_list, Store.loadAccount(this, slot).displayName()));
        LinearLayout card = Ui.card(this);
        if (entries.isEmpty()) {
            content.addView(Ui.emptyState(this, R.drawable.ic_list,
                    "Chưa có hoạt động",
                    "Hoạt động tự động sẽ hiện ở đây.", null, 0, null));
            return;
        } else {
            int shown = 0;
            for (AutoLog.Entry e : entries) {
                if (shown >= 50) break;
                if (shown > 0) card.addView(Ui.divider(this));
                shown++;
                TextView tv = Ui.label(this,
                        new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                                .format(new Date(e.time)) + " · " + e.text,
                        Ui.FIELD_LABEL_SP, "payment".equals(e.type)
                                ? Ui.danger(this) : Ui.text(this), false);
                tv.setEllipsize(null);
                tv.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 2),
                        Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 2));
                card.addView(tv);
            }
        }
        content.addView(card);
        if (!entries.isEmpty()) {
            View clear = Ui.iconLabelButton(this, R.drawable.ic_trash,
                    "Xoá nhật ký", false, true, v -> {
                        AutoLog.clear(this, slot);
                        rebuild();
                    });
            LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP));
            clearLp.setMargins(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.PAGE_MARGIN_DP),
                    Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
            clear.setLayoutParams(clearLp);
            content.addView(clear);
        }
    }
}
