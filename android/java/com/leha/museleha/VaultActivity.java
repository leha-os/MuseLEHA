/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Connectors (shared connection profiles): GitHub/Facebook/Google/Cloudflare/
 * aaPanel/phpMyAdmin/cPanel/WordPress/custom. These are CONNECTORS, not
 * Muse accounts: never in the account strip. One login per connector in
 * this isolated :vault profile; Muse accounts request access, the main
 * Muse (designated approver) / Ha approves from the queue, grants are
 * time-limited and revocable, everything is audit-logged. Cookies stay in
 * this profile — never copied into a Muse profile, passwords never stored
 * or displayed.
 */
public final class VaultActivity extends Activity {
    private FrameLayout root;
    private WebView webView;
    private VaultStore.Service openService;
    private boolean ownerMode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        try {
            WebView.setDataDirectorySuffix("vault");
        } catch (IllegalStateException ignored) {
        }
        super.onCreate(savedInstanceState);
        Ui.applyWindowChrome(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.bg(this));
        setContentView(root);
        showList();
    }

    @Override
    public void onBackPressed() {
        if (webView != null) {
            if (webView.canGoBack()) { webView.goBack(); return; }
            closeWeb();
            return;
        }
        super.onBackPressed();
    }

    private String accountName(int slot) {
        return Store.loadAccount(this, slot).displayName();
    }

    // ---------- connector list ----------
    private void showList() {
        closeWebViewOnly();
        VaultStore.Data d = VaultStore.load(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 28));

        content.addView(Ui.groupTitle(this, R.drawable.ic_link, "Kết nối"));
        LinearLayout intro = Ui.card(this);
        TextView t = Ui.label(this,
                "Đăng nhập 1 lần, Muse chính duyệt khi con khác cần vào.",
                13.5f, Ui.muted(this), false);
        t.setEllipsize(null);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 13), Ui.dp(this, 16),
                Ui.dp(this, 13));
        intro.addView(t);
        content.addView(intro);

        content.addView(Ui.groupTitle(this, R.drawable.ic_shield, "Muse chính duyệt"));
        LinearLayout mainCard = Ui.card(this);
        mainCard.addView(Ui.menuRow(this, R.drawable.ic_user,
                "Muse chính: " + accountName(d.mainSlot),
                "Duyệt cho các Muse khác",
                v -> pickMain()));
        content.addView(mainCard);

        long pending = 0;
        for (VaultStore.Request r : d.requests) {
            if ("pending".equals(r.status)) pending++;
        }
        content.addView(Ui.groupTitle(this, R.drawable.ic_check_circle,
                "Hàng chờ duyệt" + (pending > 0 ? " (" + pending + ")" : "")));
        LinearLayout queue = Ui.card(this);
        boolean anyPending = false;
        for (VaultStore.Request r : d.requests) {
            if (!"pending".equals(r.status)) continue;
            anyPending = true;
            VaultStore.Service s = VaultStore.find(d, r.serviceId);
            String name = s == null ? "?" : s.name;
            queue.addView(Ui.menuRow(this,
                    s != null && s.sensitive
                            ? R.drawable.ic_alert : R.drawable.ic_link,
                    accountName(r.slot) + " xin vào " + name,
                    (r.task.isEmpty() ? "Không ghi việc" : r.task) + " · "
                            + VaultLogic.durationLabel(r.durationMs)
                            + (s != null && s.sensitive ? " · NHẠY CẢM" : ""),
                    v -> reviewRequest(r.id)));
            queue.addView(Ui.divider(this));
        }
        if (!anyPending) {
            queue.addView(Ui.menuRow(this, R.drawable.ic_check,
                    "Không có yêu cầu chờ duyệt", null, null));
        }
        content.addView(queue);

        content.addView(Ui.groupTitle(this, R.drawable.ic_layers,
                "Trình kết nối"));
        LinearLayout list = Ui.card(this);
        if (d.services.isEmpty()) {
            list.addView(Ui.emptyState(this, R.drawable.ic_link,
                    "Chưa có kết nối nào",
                    "Thêm GitHub, Facebook, aaPanel… rồi đăng nhập 1 lần.",
                    "Thêm kết nối", R.drawable.ic_plus,
                    v -> addConnector()));
        }
        for (int i = 0; i < d.services.size(); i++) {
            VaultStore.Service s = d.services.get(i);
            if (i > 0) list.addView(Ui.divider(this));
            android.widget.LinearLayout trail =
                    new android.widget.LinearLayout(this);
            trail.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            trail.setGravity(android.view.Gravity.CENTER_VERTICAL);
            trail.addView(Ui.statusPill(this,
                    s.loggedIn ? "Đã kết nối" : "Chưa kết nối", s.loggedIn));
            LinearLayout connRow = Ui.row(this, iconFor(s.name), s.name,
                    (s.sensitive ? "Nhạy cảm · " : "") + s.url,
                    trail, v -> connectorMenu(s.id));
            connRow.setOnLongClickListener(v -> {
                connectorMenu(s.id);
                return true;
            });
            list.addView(connRow);
        }
        content.addView(list);

        LinearLayout add = Ui.card(this);
        add.addView(Ui.menuRow(this, R.drawable.ic_plus, "Thêm kết nối",
                "GitHub · Facebook · Google · Cloudflare · aaPanel · "
                        + "phpMyAdmin · cPanel · WordPress · tự nhập",
                v -> addConnector()));
        content.addView(add);

        content.addView(Ui.groupTitle(this, R.drawable.ic_clock,
                "Quyền đang cấp"));
        LinearLayout grants = Ui.card(this);
        boolean anyGrant = false;
        long now = System.currentTimeMillis();
        for (VaultStore.Grant g : d.grants) {
            if (!VaultLogic.grantActive(g.expiresAt, g.revoked, now)) continue;
            anyGrant = true;
            VaultStore.Service s = VaultStore.find(d, g.serviceId);
            grants.addView(Ui.menuRow(this, R.drawable.ic_key,
                    accountName(g.slot) + " → "
                            + (s == null ? "?" : s.name),
                    "Hết hạn " + fmt(g.expiresAt)
                            + (g.task.isEmpty() ? "" : " · " + g.task),
                    v -> grantMenu(g.id, g.serviceId, g.slot)));
            grants.addView(Ui.divider(this));
        }
        if (!anyGrant) {
            grants.addView(Ui.menuRow(this, R.drawable.ic_info,
                    "Chưa cấp quyền cho Muse nào", null, null));
        }
        content.addView(grants);

        content.addView(Ui.groupTitle(this, R.drawable.ic_list, "Nhật ký"));
        LinearLayout audit = Ui.card(this);
        int from = Math.max(0, d.audit.size() - 30);
        if (d.audit.isEmpty()) {
            audit.addView(Ui.menuRow(this, R.drawable.ic_info,
                    "Chưa có nhật ký", null, null));
        }
        for (int i = d.audit.size() - 1; i >= from; i--) {
            VaultStore.Audit a = d.audit.get(i);
            audit.addView(Ui.menuRow(this, R.drawable.ic_list, a.text,
                    fmt(a.time), null));
            if (i > from) audit.addView(Ui.divider(this));
        }
        content.addView(audit);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        root.removeAllViews();
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private int iconFor(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.contains("facebook")) return R.drawable.ic_users;
        if (n.contains("google") || n.contains("gmail")
                || n.contains("drive")) return R.drawable.ic_globe;
        if (n.contains("panel") || n.contains("hosting")
                || n.contains("wordpress") || n.contains("cloudflare")) {
            return R.drawable.ic_shield;
        }
        if (n.contains("github")) return R.drawable.ic_layers;
        return R.drawable.ic_link;
    }

    private String fmt(long time) {
        return new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                .format(new Date(time));
    }

    private void pickMain() {
        List<Store.Account> used = usedAccounts();
        String[] labels = new String[used.size()];
        int[] icons = new int[used.size()];
        int checked = -1;
        VaultStore.Data d = VaultStore.load(this);
        for (int i = 0; i < used.size(); i++) {
            labels[i] = used.get(i).displayName();
            icons[i] = R.drawable.ic_user;
            if (used.get(i).slot == d.mainSlot) checked = i;
        }
        Ui.choiceSheet(this, R.drawable.ic_shield, "Chọn Muse chính duyệt",
                labels, icons, checked, which -> {
                    VaultStore.Data dd = VaultStore.load(this);
                    dd.mainSlot = used.get(which).slot;
                    VaultStore.audit(dd, "Đặt Muse chính: "
                            + used.get(which).displayName());
                    VaultStore.save(this, dd);
                    showList();
                });
    }

    private List<Store.Account> usedAccounts() {
        List<Store.Account> out = new ArrayList<>();
        for (Store.Account a : Store.loadAccounts(this)) {
            if (a.used()) out.add(a);
        }
        if (out.isEmpty()) out.add(Store.loadAccount(this, 1));
        return out;
    }

    // ---------- add connector ----------
    private void addConnector() {
        int n = VaultStore.PRESETS.length + 1;
        String[] labels = new String[n];
        int[] icons = new int[n];
        for (int i = 0; i < VaultStore.PRESETS.length; i++) {
            labels[i] = VaultStore.PRESETS[i][0]
                    + ("1".equals(VaultStore.PRESETS[i][2]) ? " · Nhạy cảm" : "");
            icons[i] = iconFor(VaultStore.PRESETS[i][0]);
        }
        labels[n - 1] = "Tự nhập tên + địa chỉ…";
        icons[n - 1] = R.drawable.ic_edit;
        Ui.choiceSheet(this, R.drawable.ic_plus, "Thêm kết nối",
                labels, icons, -1, which -> {
                    if (which < VaultStore.PRESETS.length) {
                        String[] p = VaultStore.PRESETS[which];
                        editConnector(null, p[0], p[1],
                                "1".equals(p[2]), p[3]);
                    } else {
                        editConnector(null, "", "https://", false, "");
                    }
                });
    }

    private void editConnector(String existingId, String name, String url,
                               boolean sensitive, String note) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText nameIn = input("Tên kết nối", name, false);
        EditText urlIn = input("Địa chỉ (URL)", url, false);
        box.addView(nameIn);
        box.addView(urlIn);
        final boolean[] sens = {sensitive};
        box.addView(Ui.row(this, R.drawable.ic_alert, "Nhạy cảm",
                "Panel quản trị: duyệt chặt, mặc định 15 phút",
                Ui.toggle(this, sensitive, v -> sens[0] = v), null));
        Ui.sheet(this, R.drawable.ic_link,
                existingId == null ? "Thêm kết nối" : "Sửa kết nối",
                note == null || note.isEmpty() ? null : note, box,
                Arrays.asList(Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_save, "Lưu kết nối", () -> {
                            String nm = nameIn.getText().toString().trim();
                            String u = Store.normalizeUrl(
                                    urlIn.getText().toString());
                            if (nm.isEmpty()) {
                                Toast.makeText(this, "Nhập tên kết nối",
                                        Toast.LENGTH_SHORT).show();
                                return;
                            }
                            VaultStore.Data d = VaultStore.load(this);
                            VaultStore.Service s = existingId == null
                                    ? new VaultStore.Service()
                                    : VaultStore.find(d, existingId);
                            if (s == null) s = new VaultStore.Service();
                            if (s.id.isEmpty()) s.id = VaultStore.newId();
                            s.name = nm; s.url = u; s.sensitive = sens[0];
                            if (note != null && !note.isEmpty()) s.note = note;
                            if (existingId == null) d.services.add(s);
                            VaultStore.audit(d, (existingId == null
                                    ? "Thêm kết nối " : "Sửa kết nối ") + nm);
                            VaultStore.save(this, d);
                            showList();
                        })));
    }

    private EditText input(String hint, String value, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        if (password) {
            e.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        return Ui.styleInput(this, e);
    }

    // ---------- one connector ----------
    private void connectorMenu(String id) {
        VaultStore.Data d = VaultStore.load(this);
        VaultStore.Service s = VaultStore.find(d, id);
        if (s == null) { showList(); return; }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(Ui.menuRow(this, R.drawable.ic_link,
                s.loggedIn ? "Đã kết nối — mở lại" : "Kết nối (đăng nhập 1 lần)",
                s.url, v -> openWeb(s, true, 0)));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_send,
                "Xin vào làm cho một Muse",
                "Gửi yêu cầu tới Muse chính duyệt",
                v -> requestAccess(s.id)));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_users,
                "Muse nào được xin vào",
                s.allowed.isEmpty() ? "Tất cả Muse (vẫn phải duyệt)"
                        : s.allowed.size() + " Muse",
                v -> pickAllowed(s.id)));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_edit, "Sửa kết nối",
                null, v -> editConnector(s.id, s.name, s.url,
                        s.sensitive, s.note)));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_external,
                "Mở bằng trình duyệt hệ thống",
                "Dự phòng khi dịch vụ chặn đăng nhập trong app",
                v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse(s.url)));
                    } catch (Exception e) {
                        Toast.makeText(this, "Không mở được trình duyệt",
                                Toast.LENGTH_SHORT).show();
                    }
                }));
        box.addView(Ui.divider(this));
        box.addView(Ui.menuRow(this, R.drawable.ic_x, "Ngắt kết nối",
                "Xoá phiên đăng nhập của kết nối này",
                v -> disconnect(s.id)));
        box.addView(Ui.divider(this));
        box.addView(Ui.row(this, R.drawable.ic_trash, "Xoá kết nối",
                "Xoá hẳn " + s.name + " khỏi danh sách kết nối",
                Ui.valueChevron(this, null),
                v -> confirmDeleteConnector(s.id), true));
        String msg = s.sensitive
                ? "Nhạy cảm · duyệt từng lần · 15 phút"
                : (s.loggedIn ? "Đã kết nối" : "Chưa kết nối");
        Ui.sheet(this, iconFor(s.name), s.name, msg, box,
                Arrays.asList(new Ui.Action(R.drawable.ic_x, "Đóng",
                        false, false, null)));
    }

    private void confirmDeleteConnector(String id) {
        VaultStore.Data d0 = VaultStore.load(this);
        VaultStore.Service s0 = VaultStore.find(d0, id);
        String name = s0 == null ? "kết nối này" : s0.name;
        Ui.confirm(this, R.drawable.ic_trash,
                "Xoá kết nối " + name + "?",
                "Kết nối " + name + ", phiên đăng nhập của nó và mọi "
                        + "quyền đang cấp sẽ bị xoá, không khôi phục "
                        + "lại được. Muốn dùng lại phải thêm và đăng "
                        + "nhập lại từ đầu. Các kết nối khác dùng chung "
                        + "hồ sơ phiên nên cũng có thể phải đăng nhập lại.",
                R.drawable.ic_trash, "Xoá kết nối", true, () -> {
                    VaultStore.Data d = VaultStore.load(this);
                    String deleted = VaultStore.deleteService(d, id);
                    // Shared vault profile: clearing its session logs
                    // the other connectors out too; say so honestly.
                    for (VaultStore.Service other : d.services) {
                        other.loggedIn = false;
                    }
                    VaultStore.save(this, d);
                    try {
                        CookieManager.getInstance().removeAllCookies(null);
                        android.webkit.WebStorage.getInstance()
                                .deleteAllData();
                    } catch (Exception ignored) {
                    }
                    if (deleted != null) {
                        android.widget.Toast.makeText(this,
                                "Đã xoá kết nối " + deleted,
                                android.widget.Toast.LENGTH_LONG).show();
                    }
                    showList();
                });
    }

    private void disconnect(String id) {
        Ui.confirm(this, R.drawable.ic_x, "Ngắt kết nối?",
                "Phiên đăng nhập của kết nối này sẽ bị xoá, các quyền đang "
                        + "cấp bị thu hồi. Lần sau phải đăng nhập lại.",
                R.drawable.ic_x, "Ngắt kết nối", true, () -> {
                    VaultStore.Data d = VaultStore.load(this);
                    VaultStore.Service s = VaultStore.find(d, id);
                    if (s != null) {
                        s.loggedIn = false;
                        for (VaultStore.Grant g : d.grants) {
                            if (g.serviceId.equals(id)) g.revoked = true;
                        }
                        VaultStore.audit(d, "Ngắt kết nối " + s.name);
                        VaultStore.save(this, d);
                    }
                    try {
                        CookieManager.getInstance().removeAllCookies(null);
                        android.webkit.WebStorage.getInstance()
                                .deleteAllData();
                    } catch (Exception ignored) {
                    }
                    showList();
                });
    }

    private void pickAllowed(String id) {
        VaultStore.Data d = VaultStore.load(this);
        VaultStore.Service s = VaultStore.find(d, id);
        if (s == null) return;
        List<Store.Account> used = usedAccounts();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        List<Integer> chosen = new ArrayList<>(s.allowed);
        for (Store.Account a : used) {
            box.addView(Ui.row(this, R.drawable.ic_user, a.displayName(),
                    a.slot == d.mainSlot ? "Muse chính" : null,
                    Ui.toggle(this, chosen.contains(a.slot), v -> {
                        if (v) { if (!chosen.contains(a.slot)) chosen.add(a.slot); }
                        else chosen.remove((Integer) a.slot);
                    }), null));
            box.addView(Ui.divider(this));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        Ui.sheet(this, R.drawable.ic_users, "Muse được xin vào " + s.name,
                "Tắt hết = mọi Muse đều xin được, nhưng vẫn phải duyệt.",
                scroll, Arrays.asList(Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_save, "Lưu quyền", () -> {
                            VaultStore.Data dd = VaultStore.load(this);
                            VaultStore.Service ss = VaultStore.find(dd, id);
                            if (ss != null) {
                                ss.allowed = new ArrayList<>(chosen);
                                VaultStore.audit(dd, "Đổi quyền xin vào "
                                        + ss.name + ": "
                                        + (chosen.isEmpty() ? "tất cả"
                                        : chosen.size() + " Muse"));
                                VaultStore.save(this, dd);
                            }
                            showList();
                        })));
    }

    // ---------- request / approve ----------
    private void requestAccess(String serviceId) {
        VaultStore.Data d = VaultStore.load(this);
        VaultStore.Service s = VaultStore.find(d, serviceId);
        if (s == null) return;
        List<Store.Account> used = usedAccounts();
        String[] labels = new String[used.size()];
        int[] icons = new int[used.size()];
        for (int i = 0; i < used.size(); i++) {
            labels[i] = used.get(i).displayName()
                    + (used.get(i).slot == d.mainSlot ? " (Muse chính)" : "");
            icons[i] = R.drawable.ic_user;
        }
        Ui.choiceSheet(this, R.drawable.ic_send,
                "Muse nào xin vào " + s.name + "?", labels, icons, -1,
                which -> {
                    int slot = used.get(which).slot;
                    if (!VaultLogic.canRequest(s.allowed, slot)) {
                        Toast.makeText(this, accountName(slot)
                                        + " không có quyền xin vào " + s.name,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    requestForm(s, slot);
                });
    }

    private void requestForm(VaultStore.Service s, int slot) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText task = input("Việc cần làm (vd: sửa DNS, đăng bài…)", "",
                false);
        box.addView(task);
        long def = VaultLogic.defaultDurationMs(s.sensitive);
        final long[] dur = {def};
        String[] durLabels = {"15 phút", "1 giờ", "Phiên làm việc"};
        long[] durValues = {VaultLogic.MIN_15, VaultLogic.HOUR_1,
                VaultLogic.SESSION};
        for (int i = 0; i < durLabels.length; i++) {
            final long v = durValues[i];
            box.addView(Ui.row(this, R.drawable.ic_clock, durLabels[i],
                    v == def ? "Mặc định" : null,
                    Ui.toggle(this, v == def, on -> { if (on) dur[0] = v; }),
                    null));
        }
        Ui.sheet(this, R.drawable.ic_send,
                accountName(slot) + " xin vào " + s.name,
                "Yêu cầu vào hàng chờ của Muse chính ("
                        + accountName(VaultStore.load(this).mainSlot) + ").",
                box, Arrays.asList(Ui.cancelAction(),
                        Ui.primary(R.drawable.ic_send, "Gửi yêu cầu", () -> {
                            VaultStore.Data d = VaultStore.load(this);
                            VaultStore.Request r = new VaultStore.Request();
                            r.id = VaultStore.newId();
                            r.serviceId = s.id; r.slot = slot;
                            r.task = task.getText().toString().trim();
                            r.durationMs = VaultLogic.clampDurationMs(
                                    s.sensitive, dur[0]);
                            r.createdAt = System.currentTimeMillis();
                            d.requests.add(r);
                            VaultStore.audit(d, accountName(slot)
                                    + " xin vào " + s.name + " ("
                                    + VaultLogic.durationLabel(r.durationMs)
                                    + ")");
                            VaultStore.save(this, d);
                            Toast.makeText(this,
                                    "Đã gửi yêu cầu, chờ Muse chính duyệt",
                                    Toast.LENGTH_LONG).show();
                            showList();
                        })));
    }

    private void reviewRequest(String requestId) {
        VaultStore.Data d = VaultStore.load(this);
        VaultStore.Request req = null;
        for (VaultStore.Request r : d.requests) {
            if (r.id.equals(requestId)) req = r;
        }
        if (req == null) { showList(); return; }
        VaultStore.Service s = VaultStore.find(d, req.serviceId);
        String sName = s == null ? "?" : s.name;
        boolean sensitive = s != null && s.sensitive;
        String msg = accountName(req.slot) + " xin vào " + sName
                + " trong " + VaultLogic.durationLabel(req.durationMs)
                + (req.task.isEmpty() ? "" : "\nViệc: " + req.task)
                + "\nMuse chính duyệt: " + accountName(d.mainSlot)
                + (sensitive
                ? "\nNHẠY CẢM: xác nhận kỹ trước khi cấp." : "");
        final VaultStore.Request fr = req;
        Ui.sheet(this, sensitive ? R.drawable.ic_alert : R.drawable.ic_key,
                "Duyệt yêu cầu", msg, null, Arrays.asList(
                        new Ui.Action(R.drawable.ic_x, "Từ chối", false, true,
                                () -> decide(fr.id, false)),
                        Ui.primary(R.drawable.ic_check, "Duyệt cho vào",
                                () -> {
                                    if (VaultLogic.needsStrictConfirm(
                                            sensitive)) {
                                        Ui.confirm(this, R.drawable.ic_alert,
                                                "Cấp quyền nhạy cảm?",
                                                "Cấp cho "
                                                        + accountName(fr.slot)
                                                        + " vào " + sName
                                                        + " trong "
                                                        + VaultLogic
                                                        .durationLabel(
                                                                fr.durationMs)
                                                        + "? Thu hồi được "
                                                        + "bất cứ lúc nào.",
                                                R.drawable.ic_check,
                                                "Xác nhận cấp", true,
                                                () -> decide(fr.id, true));
                                    } else {
                                        decide(fr.id, true);
                                    }
                                })));
    }

    private void decide(String requestId, boolean approve) {
        VaultStore.Data d = VaultStore.load(this);
        for (VaultStore.Request r : d.requests) {
            if (!r.id.equals(requestId)) continue;
            VaultStore.Service s = VaultStore.find(d, r.serviceId);
            String sName = s == null ? "?" : s.name;
            r.status = approve ? "approved" : "denied";
            if (approve) {
                VaultStore.Grant g = new VaultStore.Grant();
                g.id = VaultStore.newId();
                g.serviceId = r.serviceId; g.slot = r.slot; g.task = r.task;
                g.expiresAt = System.currentTimeMillis()
                        + VaultLogic.clampDurationMs(
                        s != null && s.sensitive, r.durationMs);
                d.grants.add(g);
                VaultStore.audit(d, "Muse chính duyệt "
                        + accountName(r.slot) + " vào " + sName + " đến "
                        + fmt(g.expiresAt));
            } else {
                VaultStore.audit(d, "Từ chối " + accountName(r.slot)
                        + " vào " + sName);
            }
        }
        VaultStore.save(this, d);
        showList();
    }

    private void grantMenu(String grantId, String serviceId, int slot) {
        Ui.sheet(this, R.drawable.ic_key, "Quyền đang cấp", null, null,
                Arrays.asList(Ui.cancelAction(),
                        new Ui.Action(R.drawable.ic_x, "Thu hồi quyền",
                                false, true, () -> revokeGrant(grantId)),
                        Ui.primary(R.drawable.ic_link, "Mở vào làm",
                                () -> openForGrant(serviceId, slot))));
    }

    private void revokeGrant(String grantId) {
        Ui.confirm(this, R.drawable.ic_x, "Thu hồi quyền?",
                "Muse này sẽ không vào được kết nối nữa ngay lập tức.",
                R.drawable.ic_x, "Thu hồi", true, () -> {
                    VaultStore.Data d = VaultStore.load(this);
                    for (VaultStore.Grant g : d.grants) {
                        if (g.id.equals(grantId)) {
                            g.revoked = true;
                            VaultStore.Service s =
                                    VaultStore.find(d, g.serviceId);
                            VaultStore.audit(d, "Thu hồi quyền "
                                    + accountName(g.slot) + " → "
                                    + (s == null ? "?" : s.name));
                        }
                    }
                    VaultStore.save(this, d);
                    showList();
                });
    }

    // ---------- shared session window ----------
    private void openWeb(VaultStore.Service s, boolean owner, int forSlot) {
        openService = s;
        ownerMode = owner;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Ui.surface(this));
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8),
                Ui.dp(this, 4));
        bar.addView(Ui.iconButton(this, R.drawable.ic_arrow_left, "Kết nối",
                Ui.text(this), v -> closeWeb()));
        TextView title = Ui.label(this, s.name
                        + (owner ? " · đăng nhập 1 lần"
                        : " · " + accountName(forSlot) + " đang làm"),
                14, Ui.text(this), true);
        title.setSingleLine(true);
        bar.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (owner) {
            bar.addView(Ui.iconButton(this, R.drawable.ic_check,
                    "Xong", Ui.accent(this), v -> {
                        VaultStore.Data d = VaultStore.load(this);
                        VaultStore.Service ss = VaultStore.find(d, s.id);
                        if (ss != null) {
                            ss.loggedIn = true;
                            VaultStore.audit(d, "Đã kết nối " + ss.name);
                            VaultStore.save(this, d);
                        }
                        Toast.makeText(this, "Đã kết nối " + s.name,
                                Toast.LENGTH_SHORT).show();
                        closeWeb();
                    }));
        }
        bar.addView(Ui.iconButton(this, R.drawable.ic_refresh, "Tải lại",
                Ui.text(this), v -> { if (webView != null) webView.reload(); }));
        col.addView(bar);

        webView = new WebView(this);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        String ua = ws.getUserAgentString();
        if (ua != null) ws.setUserAgentString(ua.replace("; wv", ""));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view,
                                                    WebResourceRequest req) {
                String u = req.getUrl() == null ? "" : req.getUrl().toString();
                if (u.startsWith("http://") || u.startsWith("https://")) {
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse(u)));
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req,
                                        WebResourceError err) {
                if (req.isForMainFrame()) {
                    Toast.makeText(VaultActivity.this,
                            "Không tải được trang. Kiểm tra địa chỉ/mạng, "
                                    + "hoặc mở bằng trình duyệt hệ thống.",
                            Toast.LENGTH_LONG).show();
                }
            }
        });
        col.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.removeAllViews();
        root.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        webView.loadUrl(s.url);
        VaultStore.Data d = VaultStore.load(this);
        VaultStore.audit(d, (owner ? "Mở kết nối " : accountName(forSlot)
                + " vào làm ") + s.name);
        VaultStore.save(this, d);
    }

    /** Open for a Muse only with a live grant (called from grant rows). */
    public void openForGrant(String serviceId, int slot) {
        VaultStore.Data d = VaultStore.load(this);
        VaultStore.Service s = VaultStore.find(d, serviceId);
        if (s == null || VaultStore.activeGrant(d, serviceId, slot) == null) {
            Toast.makeText(this, "Chưa được duyệt hoặc quyền đã hết hạn",
                    Toast.LENGTH_LONG).show();
            return;
        }
        openWeb(s, false, slot);
    }

    private void closeWebViewOnly() {
        if (webView != null) {
            try { webView.destroy(); } catch (Exception ignored) {}
            webView = null;
        }
    }

    private void closeWeb() {
        closeWebViewOnly();
        openService = null;
        showList();
    }
}
