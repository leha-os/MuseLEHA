package com.leha.museleha;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * TEAM MUSE COORDINATION MODE UI ("Đội Muse phối hợp"): list workflows,
 * create/edit (roles, checklist, input files, wakeup schedule, rounds,
 * pacing, approval gate), detail (status, steps log, run history,
 * run-now, pause/resume, approve final, view report).
 *
 * Every action is icon + Vietnamese label via Ui helpers (iconButton,
 * iconLabelButton, pill, row, choiceSheet, sheet). Registered in the
 * manifest as com.leha.museleha.TeamActivity (main process).
 */
public class TeamActivity extends Activity {
    private static final int SCREEN_LIST = 0;
    private static final int SCREEN_DETAIL = 1;
    private static final int SCREEN_EDIT = 2;
    private static final int REQ_INPUT_FILES = 7101;

    private int screen = SCREEN_LIST;
    private int teamTargetSlot = 0; // 0 = tất cả Muse
    private boolean teamAutoRelay = true;
    private String teamThread = "all";
    private long detailId;
    private TeamStore.Workflow draft;   // edit-screen working copy
    private boolean draftIsNew;
    private String lastSignature = "";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            if (screen != SCREEN_EDIT) {
                String sig = signature();
                if (!sig.equals(lastSignature)) {
                    lastSignature = sig;
                    render();
                }
            }
            handler.postDelayed(this, 3000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.applyWindowChrome(this);
        long openId = getIntent() != null
                ? getIntent().getLongExtra(TeamStore.EXTRA_TEAM_ID, 0) : 0;
        if (openId > 0 && TeamStore.find(this, openId) != null) {
            detailId = openId;
            screen = SCREEN_DETAIL;
        }
        lastSignature = signature();
        render();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        long openId = intent != null
                ? intent.getLongExtra(TeamStore.EXTRA_TEAM_ID, 0) : 0;
        if (openId > 0 && TeamStore.find(this, openId) != null) {
            detailId = openId;
            screen = SCREEN_DETAIL;
            lastSignature = signature();
            render();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(refresher);
        handler.postDelayed(refresher, 3000);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresher);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (screen == SCREEN_EDIT) {
            cancelEdit();
        } else if (screen == SCREEN_DETAIL) {
            screen = SCREEN_LIST;
            lastSignature = signature();
            render();
        } else {
            super.onBackPressed();
        }
    }

    private String signature() {
        StringBuilder sb = new StringBuilder();
        sb.append(screen).append('|').append(detailId);
        sb.append('|').append(TeamChatStore.load(this).size());
        for (TeamStore.Workflow wf : TeamStore.loadAll(this)) {
            sb.append('|').append(wf.id).append(':').append(wf.status)
                    .append(':').append(wf.currentStep).append(':')
                    .append(wf.currentRound).append(':').append(wf.nextWakeup)
                    .append(':').append(wf.log.size()).append(':')
                    .append(wf.updatedAt);
        }
        return sb.toString();
    }

    private void render() {
        if (screen == SCREEN_DETAIL) renderDetail();
        else if (screen == SCREEN_EDIT) renderEdit();
        else renderList();
    }

    // ---------- shared chrome ----------

    private LinearLayout page(String title, View... topActions) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(Ui.dp(this, Ui.HEADER_HEIGHT_DP));
        bar.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP));
        bar.addView(Ui.iconButton(this, R.drawable.ic_arrow_left, "Quay lại",
                Ui.text(this), v -> onBackPressed()));
        TextView t = Ui.label(this, title, Ui.PAGE_TITLE_SP, Ui.text(this), true);
        t.setSingleLine(true);
        t.setPadding(Ui.dp(this, Ui.SPACING_DP * 2), 0, 0, 0);
        bar.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        for (View action : topActions) bar.addView(action);
        root.addView(bar);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP), Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP));
        View wfTab = Ui.iconLabelButton(this, R.drawable.ic_users, "Workflow", true, false, v -> { screen = SCREEN_LIST; render(); });
        tabs.addView(wfTab, new LinearLayout.LayoutParams(0, Ui.dp(this, Ui.TOUCH_MIN_DP), 1f));
        root.addView(tabs);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, Ui.dp(this, Ui.SPACING_DP * 3));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        return body;
    }

    private View statusPill(TeamStore.Workflow wf) {
        int icon;
        int bg;
        int fg;
        switch (wf.status) {
            case TeamEngine.ST_RUNNING:
                icon = R.drawable.ic_refresh;
                bg = Ui.accent(this);
                fg = Ui.onAccent(this);
                break;
            case TeamEngine.ST_WAIT_APPROVAL:
                icon = R.drawable.ic_bell;
                bg = Ui.warning(this);
                fg = Color.WHITE;
                break;
            case TeamEngine.ST_DONE:
                icon = R.drawable.ic_check_circle;
                bg = Ui.success(this);
                fg = Color.WHITE;
                break;
            case TeamEngine.ST_ERROR:
                icon = R.drawable.ic_alert;
                bg = Ui.danger(this);
                fg = Color.WHITE;
                break;
            case TeamEngine.ST_PAUSED:
                icon = R.drawable.ic_pause;
                bg = Ui.surfaceMuted(this);
                fg = Ui.text(this);
                break;
            default:
                icon = R.drawable.ic_clock;
                bg = Ui.surfaceMuted(this);
                fg = Ui.text(this);
                break;
        }
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(Ui.dp(this, 12), Ui.dp(this, Ui.SPACING_DP), Ui.dp(this, 12), Ui.dp(this, Ui.SPACING_DP));
        pill.setBackground(Ui.rounded(bg, Ui.dp(this, Ui.RADIUS_PILL)));
        pill.setContentDescription(wf.statusLabel());
        android.widget.ImageView iv = Ui.icon(this, icon, fg, Ui.ICON_GLYPH_DP - 4);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                Ui.dp(this, Ui.ICON_GLYPH_DP - 4), Ui.dp(this, Ui.ICON_GLYPH_DP - 4));
        ilp.setMargins(0, 0, Ui.dp(this, Ui.SPACING_DP), 0);
        iv.setLayoutParams(ilp);
        pill.addView(iv);
        TextView tv = Ui.label(this, wf.statusLabel(), Ui.SECONDARY_SP, fg, true);
        tv.setSingleLine(true);
        pill.addView(tv);
        return pill;
    }

    private String roleLine(TeamStore.Workflow wf) {
        return "Làm: " + accountName(wf.lam.slot)
                + " · Kiểm: " + accountName(wf.kiem.slot)
                + " · Chốt: " + accountName(wf.chot.slot);
    }

    private String accountName(int slot) {
        return slot >= 1 && slot <= Store.SLOTS
                ? Store.loadAccount(this, slot).displayName() : "—";
    }

    private String roleDetail(TeamStore.Role role) {
        if (role == null || role.slot <= 0) return "Chỉ lưu trong app";
        return accountName(role.slot);
    }

    private String wakeupLine(TeamStore.Workflow wf) {
        if (!wf.wakeupEnabled) return "Đánh thức: tắt";
        String s = "Đánh thức " + wf.timeLabel() + " · "
                + TeamEngine.repeatLabel(wf.repeat);
        if (wf.nextWakeup > 0) {
            s += " · lần tới " + new SimpleDateFormat("dd/MM HH:mm",
                    Locale.getDefault()).format(new Date(wf.nextWakeup));
        }
        return s;
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    // ---------- list screen ----------

    private void renderList() {
        LinearLayout body = page("Đội Muse phối hợp",
                Ui.iconButton(this, R.drawable.ic_plus, "Tạo mới",
                        Ui.accent(this), v -> startCreate()));
        List<TeamStore.Workflow> workflows = TeamStore.loadAll(this);
        body.addView(stepper());
        renderCommonFrame(body);
        if (workflows.isEmpty()) {
            body.addView(Ui.emptyState(this, R.drawable.ic_users,
                    "Chưa có quy trình phối hợp",
                    "Tạo quy trình để các Muse tự phối hợp.",
                    "Tạo quy trình đầu tiên", R.drawable.ic_plus,
                    v -> startCreate()));
            LinearLayout tpl = new LinearLayout(this);
            tpl.setOrientation(LinearLayout.HORIZONTAL);
            tpl.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), 0, Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
            View tplBtn = Ui.iconLabelButton(this, R.drawable.ic_zap,
                    "Dùng mẫu có sẵn", true, false,
                    v -> chooseTemplate());
            tpl.addView(tplBtn, new LinearLayout.LayoutParams(0,
                    Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP), 1f));
            body.addView(tpl);
        } else {
            body.addView(Ui.groupTitle(this, R.drawable.ic_list, "Quy trình"));
            for (TeamStore.Workflow wf : workflows) {
                body.addView(workflowCard(wf));
            }
        }
        if (!workflows.isEmpty()) {
            LinearLayout tpl2 = new LinearLayout(this);
            tpl2.setOrientation(LinearLayout.HORIZONTAL);
            tpl2.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                    Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
            tpl2.addView(Ui.iconLabelButton(this, R.drawable.ic_zap,
                    "Workflow mẫu", false, false, v -> chooseTemplate()),
                    new LinearLayout.LayoutParams(0, Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP), 1f));
            body.addView(tpl2);
        }
        body.addView(Ui.groupTitle(this, R.drawable.ic_info, "Giới hạn cần biết"));
        LinearLayout note = Ui.card(this);
        TextView noteText = Ui.label(this,
                "Chạy qua web Muse; bật Tự tải tệp để thu file. "
                        + "Bạn duyệt bản final trước khi gửi ra ngoài.",
                Ui.SECONDARY_SP, Ui.muted(this), false);
        noteText.setEllipsize(null);
        noteText.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 6),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 12));
        noteText.setLineSpacing(Ui.dp(this, Ui.SPACING_DP / 2), 1f);
        note.addView(noteText);
        body.addView(note);
    }

    /** Compact stepper: Làm → Kiểm chéo → Chốt final, one row in a card. */
    private View stepper() {
        LinearLayout card = Ui.groupedCard(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setMinimumHeight(Ui.dp(this, Ui.TOUCH_MIN_DP));
        row.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 2));
        row.setContentDescription("Làm → Kiểm chéo → Chốt final");
        String[] steps = {"Làm", "Kiểm chéo", "Chốt final"};
        int[] icons = {R.drawable.ic_edit, R.drawable.ic_search,
                R.drawable.ic_check_circle};
        for (int i = 0; i < steps.length; i++) {
            if (i > 0) {
                TextView arrow = Ui.label(this, "→", Ui.FIELD_LABEL_SP,
                        Ui.muted(this), true);
                arrow.setPadding(Ui.dp(this, Ui.SPACING_DP * 2), 0,
                        Ui.dp(this, Ui.SPACING_DP * 2), 0);
                row.addView(arrow);
            }
            row.addView(Ui.icon(this, icons[i], Ui.accent(this),
                    Ui.ICON_GLYPH_DP - 4));
            TextView step = Ui.label(this, steps[i], Ui.FIELD_LABEL_SP,
                    Ui.text(this), true);
            step.setSingleLine(true);
            step.setPadding(Ui.dp(this, Ui.SPACING_DP), 0, 0, 0);
            row.addView(step);
        }
        card.addView(row);
        return card;
    }

    /** Member chip: avatar + name + role (Chủ đội/Thành viên) + status
     *  dot + "Đang mở"/"Chưa mở". Chips scroll sideways so the status,
     *  chat and composer stay on one screen. */
    private View memberChip(View avatar, String name, String role, boolean open) {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setMinimumHeight(Ui.dp(this, Ui.TOUCH_MIN_DP));
        chip.setPadding(Ui.dp(this, Ui.SPACING_DP * 2), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, 12), Ui.dp(this, Ui.SPACING_DP));
        chip.setBackground(Ui.rounded(Ui.surface(this), Ui.dp(this, Ui.RADIUS_BUTTON)));
        chip.setElevation(Ui.dp(this, 1));
        chip.setContentDescription(name + " · " + role + " · "
                + (open ? "Đang mở" : "Chưa mở"));
        chip.addView(avatar);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(this, Ui.SPACING_DP), 0, 0, 0);
        TextView n = Ui.label(this, name, Ui.FIELD_LABEL_SP, Ui.text(this), true);
        n.setSingleLine(true);
        texts.addView(n);
        LinearLayout status = new LinearLayout(this);
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        dot.setBackground(Ui.circle(open ? Ui.success(this) : Ui.muted(this)));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                Ui.dp(this, Ui.SPACING_DP * 2), Ui.dp(this, Ui.SPACING_DP * 2));
        dotLp.setMargins(0, 0, Ui.dp(this, Ui.SPACING_DP), 0);
        dot.setLayoutParams(dotLp);
        status.addView(dot);
        TextView st = Ui.label(this, role + " · " + (open ? "Đang mở" : "Chưa mở"),
                Ui.SECTION_SP, Ui.muted(this), false);
        st.setSingleLine(true);
        status.addView(st);
        texts.addView(status);
        chip.addView(texts);
        return chip;
    }

    /** One common frame: presence, threads, messages/product
     *  cards with approval, composer with auto-relay toggle. */
    private void renderCommonFrame(LinearLayout body) {
        body.addView(Ui.groupTitle(this, R.drawable.ic_message,
                "Khung trao đổi chung"));
        // Presence chips: Bạn (Chủ đội) + every used Muse (Thành viên).
        java.util.List<Integer> warm = Store.openOrder(this);
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP));
        View you = memberChip(Ui.avatar(this, "B", Ui.accent(this),
                Ui.ICON_BOX_DP - 4, Ui.FIELD_LABEL_SP), "Bạn", "Chủ đội", true);
        chipRow.addView(you);
        for (Store.Account a : Store.loadAccounts(this)) {
            if (!a.used()) continue;
            View chip = memberChip(Ui.avatarView(this, a, Ui.ICON_BOX_DP - 4,
                    Ui.FIELD_LABEL_SP), a.displayName(), "Thành viên",
                    warm.contains(a.slot));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMargins(Ui.dp(this, Ui.SPACING_DP * 2), 0, 0, 0);
            chip.setLayoutParams(clp);
            chipRow.addView(chip);
        }
        android.widget.HorizontalScrollView chipScroll =
                new android.widget.HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.addView(chipRow);
        body.addView(chipScroll);

        java.util.List<TeamChatStore.Message> messages =
                TeamChatStore.load(this);
        // Thread filter chips: Tất cả / Trao đổi chung / workflows.
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 2));
        String[][] chipDefs = {{"all", "Tất cả"},
                {"direct", "Trao đổi chung"}};
        for (String[] def : chipDefs) {
            final String key = def[0];
            View b = Ui.iconLabelButton(this, R.drawable.ic_message,
                    def[1], key.equals(teamThread), false,
                    v -> { teamThread = key; render(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, Ui.dp(this, Ui.TOUCH_MIN_DP), 1f);
            if (!"all".equals(key)) lp.setMargins(Ui.dp(this, Ui.SPACING_DP * 2), 0, 0, 0);
            chips.addView(b, lp);
        }
        body.addView(chips);

        LinearLayout feed = Ui.card(this);
        int shown = 0;
        for (TeamChatStore.Message m : messages) {
            if (!"all".equals(teamThread)
                    && !teamThread.equals(m.threadId)) continue;
            shown++;
            if (shown > 1) feed.addView(Ui.divider(this));
            String status = "awaiting-approval".equals(m.status)
                    ? "Chờ duyệt" : "approved".equals(m.status)
                    ? "Đã duyệt" : "rejected".equals(m.status)
                    ? "Đã từ chối" : "failed".equals(m.status)
                    ? "Chưa gửi được" : "Đã chuyển tiếp";
            String sub = (m.toLabel.isEmpty() ? "" : "→ " + m.toLabel + " · ")
                    + status
                    + (m.detail.isEmpty() ? "" : " · " + m.detail)
                    + (m.fileName.isEmpty() ? "" : " · " + m.fileName);
            feed.addView(Ui.row(this,
                    "product".equals(m.kind) ? R.drawable.ic_folder
                            : R.drawable.ic_message,
                    m.fromLabel + ": " + m.text, sub, null, null));
            if ("awaiting-approval".equals(m.status)) {
                final long mid = m.id;
                feed.addView(Ui.menuRow(this, R.drawable.ic_check,
                        "Duyệt & chuyển tiếp", null, v -> {
                            boolean ok = true;
                            for (String part : m.targets.split(",")) {
                                if (part.trim().isEmpty()) continue;
                                ok &= TeamChatStore.relay(this,
                                        Integer.parseInt(part.trim()), m.text);
                            }
                            TeamChatStore.update(this, mid,
                                    ok ? "approved" : "failed",
                                    ok ? "Đã duyệt và chuyển tiếp"
                                            : "Chưa gửi được");
                            render();
                        }));
                feed.addView(Ui.menuRow(this, R.drawable.ic_x,
                        "Từ chối", null, v -> {
                            TeamChatStore.update(this, mid, "rejected",
                                    "Đã từ chối");
                            render();
                        }));
            }
        }
        if (shown == 0) {
            TextView empty = Ui.label(this,
                    "Chưa có trao đổi nào. Nhắn ở ô dưới để giao việc cho cả đội.",
                    Ui.SECONDARY_SP, Ui.muted(this), false);
            empty.setEllipsize(null);
            empty.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 6),
                    Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 12));
            feed.addView(empty);
        }
        body.addView(feed);

        // Composer: target, auto-relay, message, send.
        LinearLayout composer = Ui.card(this);
        java.util.List<Store.Account> used = new ArrayList<>();
        for (Store.Account a : Store.loadAccounts(this)) {
            if (a.used()) used.add(a);
        }
        String targetLabel = teamTargetSlot == 0 ? "Tất cả Muse"
                : accountName(teamTargetSlot);
        composer.addView(Ui.row(this, R.drawable.ic_users, "Gửi tới",
                targetLabel, Ui.valueChevron(this, targetLabel), v -> {
                    String[] names = new String[used.size() + 1];
                    int[] icons = new int[used.size() + 1];
                    names[0] = "Tất cả Muse";
                    icons[0] = R.drawable.ic_users;
                    int sel = 0;
                    for (int i = 0; i < used.size(); i++) {
                        names[i + 1] = used.get(i).displayName();
                        icons[i + 1] = R.drawable.ic_user;
                        if (used.get(i).slot == teamTargetSlot) sel = i + 1;
                    }
                    Ui.choiceSheet(this, R.drawable.ic_users, "Gửi tới",
                            names, icons, sel, which -> {
                                teamTargetSlot = which == 0 ? 0
                                        : used.get(which - 1).slot;
                                render();
                            });
                }));
        composer.addView(Ui.divider(this));
        composer.addView(Ui.row(this, R.drawable.ic_send,
                "Tự chuyển tiếp",
                teamAutoRelay ? "Gửi thẳng vào ô soạn tin của Muse nhận"
                        : "Đăng vào khung chung, chờ duyệt mới gửi",
                Ui.toggle(this, teamAutoRelay,
                        v -> { teamAutoRelay = v; render(); }), null));
        EditText input = new EditText(this);
        input.setHint("Nhắn chung cho cả đội/giao việc…");
        input.setMinLines(1);
        Ui.styleInput(this, input);
        LinearLayout inputPad = new LinearLayout(this);
        inputPad.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP));
        inputPad.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        composer.addView(inputPad);
        LinearLayout sendRow = new LinearLayout(this);
        sendRow.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 12));
        sendRow.addView(Ui.iconLabelButton(this, R.drawable.ic_send,
                "Gửi cho đội", true, false, v -> {
                    String text = input.getText().toString().trim();
                    if (text.isEmpty()) {
                        toast("Nhập nội dung trước");
                        return;
                    }
                    java.util.List<Integer> targets = new ArrayList<>();
                    StringBuilder toLabel = new StringBuilder();
                    if (teamTargetSlot == 0) {
                        for (Store.Account a : used) {
                            targets.add(a.slot);
                            if (toLabel.length() > 0) toLabel.append(", ");
                            toLabel.append(a.displayName());
                        }
                    } else {
                        targets.add(teamTargetSlot);
                        toLabel.append(accountName(teamTargetSlot));
                    }
                    if (targets.isEmpty()) {
                        toast("Chưa có tài khoản Muse nào");
                        return;
                    }
                    TeamChatStore.Message m = new TeamChatStore.Message();
                    m.text = text;
                    m.toLabel = toLabel.toString();
                    StringBuilder tg = new StringBuilder();
                    for (int slot : targets) {
                        if (tg.length() > 0) tg.append(",");
                        tg.append(slot);
                    }
                    m.targets = tg.toString();
                    if (!teamAutoRelay) {
                        m.status = "awaiting-approval";
                        m.detail = "Chờ duyệt trước khi chuyển tiếp";
                        TeamChatStore.add(this, m);
                        toast("Đã đăng vào khung chung, chờ duyệt");
                    } else {
                        boolean ok = true;
                        for (int slot : targets) {
                            ok &= TeamChatStore.relay(this, slot, text);
                        }
                        m.status = ok ? "sent" : "failed";
                        m.detail = ok ? "Đã chuyển tiếp"
                                : "Một số Muse chưa nhận được";
                        TeamChatStore.add(this, m);
                        toast(ok ? "Đã gửi cho đội"
                                : "Một số Muse chưa nhận được");
                    }
                    render();
                }), new LinearLayout.LayoutParams(0, Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP), 1f));
        composer.addView(sendRow);
        body.addView(composer);
    }

    private View workflowCard(TeamStore.Workflow wf) {
        LinearLayout card = Ui.card(this);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
        lp.setMargins(Ui.dp(this, Ui.PAGE_MARGIN_DP), 0, Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 12));
        card.setLayoutParams(lp);
        card.setClickable(true);
        card.setBackground(Ui.rounded(Ui.surface(this), Ui.dp(this, Ui.RADIUS_CARD)));
        card.setClipToOutline(true);
        card.setElevation(Ui.dp(this, 2));
        card.setForeground(Ui.boundedRipple(this,
                android.graphics.Color.TRANSPARENT, Ui.RADIUS_CARD));
        card.setFocusable(true);
        card.setContentDescription(wf.name);
        card.setOnClickListener(v -> {
            detailId = wf.id;
            screen = SCREEN_DETAIL;
            lastSignature = signature();
            render();
        });
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 8), Ui.dp(this, 8), 0);
        TextView name = Ui.label(this, wf.name, Ui.ROW_TEXT_SP, Ui.text(this), true);
        name.setSingleLine(false);
        name.setMaxLines(2);
        name.setEllipsize(null);
        head.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(statusPill(wf));
        card.addView(head);
        TextView roles = Ui.label(this, roleLine(wf), Ui.SECONDARY_SP, Ui.muted(this), false);
        roles.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP), Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
        roles.setSingleLine(false);
        roles.setMaxLines(2);
        roles.setEllipsize(null);
        card.addView(roles);
        TextView wake = Ui.label(this, wakeupLine(wf)
                + " · tối đa " + wf.maxRounds + " vòng kiểm chéo",
                Ui.SECONDARY_SP, Ui.muted(this), false);
        wake.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP / 2), Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
        wake.setSingleLine(false);
        wake.setMaxLines(2);
        wake.setEllipsize(null);
        card.addView(wake);
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(Ui.dp(this, 8), Ui.dp(this, Ui.SPACING_DP),
                Ui.dp(this, 12), Ui.dp(this, 12));
        View run = Ui.iconLabelButton(this, R.drawable.ic_play, "Chạy ngay",
                false, false, v -> runNow(wf.id));
        actions.addView(run, new LinearLayout.LayoutParams(0, Ui.dp(this, Ui.TOUCH_MIN_DP), 1f));
        View open = Ui.iconLabelButton(this, R.drawable.ic_eye, "Chi tiết",
                false, false, v -> {
                    detailId = wf.id;
                    screen = SCREEN_DETAIL;
                    lastSignature = signature();
                    render();
                });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, Ui.TOUCH_MIN_DP), 1f);
        olp.setMargins(Ui.dp(this, Ui.SPACING_DP * 2), 0, 0, 0);
        open.setLayoutParams(olp);
        actions.addView(open);
        card.addView(actions);
        return card;
    }

    private void runNow(long id) {
        String error = TeamStore.startRun(this, id, "Bạn bấm Chạy ngay");
        if (error != null) toast(error);
        else toast("Đã bắt đầu chạy quy trình");
        lastSignature = signature();
        render();
    }

    // ---------- detail screen ----------

    private void renderDetail() {
        TeamStore.Workflow wf = TeamStore.find(this, detailId);
        if (wf == null) {
            screen = SCREEN_LIST;
            renderList();
            return;
        }
        LinearLayout body = page(wf.name,
                Ui.iconButton(this, R.drawable.ic_edit, "Sửa",
                        Ui.accent(this), v -> startEdit(wf)));
        // Status + summary card.
        LinearLayout card = Ui.card(this);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 8), Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP));
        TextView task = Ui.label(this, wf.task, Ui.ROW_TEXT_SP, Ui.text(this), false);
        task.setLineSpacing(Ui.dp(this, Ui.SPACING_DP / 2), 1f);
        head.addView(task, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(statusPill(wf));
        card.addView(head);
        if (TeamEngine.ST_ERROR.equals(wf.status) && !wf.errorReason.isEmpty()) {
            TextView err = Ui.label(this, "Lỗi: " + wf.errorReason,
                    Ui.FIELD_LABEL_SP, Ui.danger(this), true);
            err.setEllipsize(null);
            err.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP),
                    Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 2));
            err.setLineSpacing(Ui.dp(this, Ui.SPACING_DP / 2), 1f);
            card.addView(err);
        }
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_edit, "Muse Làm",
                roleDetail(wf.lam), null, null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_search, "Muse Kiểm chéo",
                roleDetail(wf.kiem), null, null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_check_circle, "Muse Chốt final",
                roleDetail(wf.chot), null, null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_send, "Báo cáo gửi tới",
                roleDetail(wf.reportDest)
                        + (wf.approvalGate ? " · Bạn duyệt trước khi gửi" : ""),
                null, null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_clock, "Lịch đánh thức",
                wakeupLine(wf), null, null));
        card.addView(Ui.divider(this));
        card.addView(Ui.row(this, R.drawable.ic_refresh, "Vòng kiểm chéo",
                "Tối đa " + wf.maxRounds + " vòng · nghỉ " + wf.delayMinutes
                        + " phút giữa các bước"
                        + (wf.currentRound > 0
                                ? " · đang ở vòng " + wf.currentRound : ""),
                null, null));
        if (!wf.verdictSummary.isEmpty()) {
            card.addView(Ui.divider(this));
            card.addView(Ui.row(this, R.drawable.ic_list, "Kết luận kiểm chéo",
                    wf.verdictSummary.replace('\n', ' '), null, null));
        }
        body.addView(card);

        // Approval gate actions.
        if (TeamEngine.ST_WAIT_APPROVAL.equals(wf.status)) {
            body.addView(Ui.groupTitle(this, R.drawable.ic_bell, "Chờ bạn duyệt"));
            LinearLayout gate = Ui.card(this);
            TextView gateText = Ui.label(this,
                    "Chốt final đã xong. Xem báo cáo rồi duyệt để gửi tới đích, "
                            + "hoặc không gửi ra ngoài.",
                    Ui.FIELD_LABEL_SP, Ui.muted(this), false);
            gateText.setEllipsize(null);
            gateText.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 8),
                    Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP));
            gateText.setLineSpacing(Ui.dp(this, Ui.SPACING_DP / 2), 1f);
            gate.addView(gateText);
            gate.addView(actionRow(
                    Ui.iconLabelButton(this, R.drawable.ic_eye, "Xem báo cáo",
                            false, false, v -> showReport(wf)),
                    Ui.iconLabelButton(this, R.drawable.ic_check, "Duyệt gửi",
                            true, false, v -> {
                                String e = TeamStore.approveFinal(this, wf.id);
                                toast(e != null ? e : "Đã duyệt gửi báo cáo");
                                refreshNow();
                            })));
            gate.addView(actionRow(
                    Ui.iconLabelButton(this, R.drawable.ic_x, "Không gửi ra ngoài",
                            false, true, v -> {
                                String e = TeamStore.rejectFinal(this, wf.id);
                                toast(e != null ? e
                                        : "Đã giữ báo cáo trong app");
                                refreshNow();
                            }),
                    null));
            body.addView(gate);
        }

        // Main actions.
        body.addView(Ui.groupTitle(this, R.drawable.ic_zap, "Thao tác"));
        LinearLayout actions = Ui.card(this);
        actions.addView(actionRow(
                Ui.iconLabelButton(this, R.drawable.ic_play, "Chạy ngay",
                        true, false, v -> runNow(wf.id)),
                wf.paused
                        ? Ui.iconLabelButton(this, R.drawable.ic_play, "Tiếp tục",
                                false, false, v -> {
                                    TeamStore.resume(this, wf.id);
                                    toast("Đã tiếp tục quy trình");
                                    refreshNow();
                                })
                        : Ui.iconLabelButton(this, R.drawable.ic_pause, "Tạm dừng",
                                false, false, v -> {
                                    TeamStore.pause(this, wf.id);
                                    toast("Đã tạm dừng quy trình");
                                    refreshNow();
                                })));
        actions.addView(actionRow(
                Ui.iconLabelButton(this, R.drawable.ic_eye, "Xem báo cáo",
                        false, false, v -> showReport(wf)),
                Ui.iconLabelButton(this, R.drawable.ic_edit, "Sửa quy trình",
                        false, false, v -> startEdit(wf))));
        actions.addView(actionRow(
                Ui.iconLabelButton(this, R.drawable.ic_trash, "Xoá quy trình",
                        false, true, v -> Ui.confirm(this, R.drawable.ic_trash,
                                "Xoá quy trình?",
                                "Xoá \"" + wf.name + "\" cùng file đầu vào/kết quả "
                                        + "đã lưu trong app? Không xoá được các tin "
                                        + "nhắn đã gửi trong chat Muse.",
                                R.drawable.ic_trash, "Xoá", true, () -> {
                                    TeamStore.deleteWorkflow(this, wf.id);
                                    screen = SCREEN_LIST;
                                    refreshNow();
                                })),
                null));
        body.addView(actions);

        // Checklist.
        body.addView(Ui.groupTitle(this, R.drawable.ic_list, "Checklist chất lượng"));
        LinearLayout checklist = Ui.card(this);
        for (int i = 0; i < wf.checklist.size(); i++) {
            if (i > 0) checklist.addView(Ui.divider(this));
            checklist.addView(Ui.row(this, R.drawable.ic_check,
                    (i + 1) + ". " + wf.checklist.get(i), null, null, null));
        }
        body.addView(checklist);

        // Files.
        if (!wf.inputFiles.isEmpty() || !wf.resultFiles.isEmpty()
                || !wf.finalFiles.isEmpty()) {
            body.addView(Ui.groupTitle(this, R.drawable.ic_folder, "File"));
            LinearLayout files = Ui.card(this);
            boolean first = true;
            first = addFileRows(files, "Đầu vào", wf.inputFiles, first);
            first = addFileRows(files, "Kết quả", wf.resultFiles, first);
            addFileRows(files, "Final", wf.finalFiles, first);
            body.addView(files);
        }

        // Log.
        body.addView(Ui.groupTitle(this, R.drawable.ic_message, "Nhật ký các bước"));
        LinearLayout log = Ui.card(this);
        if (wf.log.isEmpty()) {
            log.addView(Ui.row(this, R.drawable.ic_info, "Chưa có nhật ký",
                    "Chạy quy trình để xem từng bước tại đây", null, null));
        } else {
            SimpleDateFormat fmt = new SimpleDateFormat("dd/MM HH:mm",
                    Locale.getDefault());
            int shown = 0;
            for (TeamStore.LogEntry e : wf.log) {
                if (shown >= 60) break;
                if (shown > 0) log.addView(Ui.divider(this));
                TextView tv = Ui.label(this,
                        fmt.format(new Date(e.time)) + " · " + e.text,
                        Ui.SECONDARY_SP, Ui.text(this), false);
                tv.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 2),
                        Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 2));
                tv.setLineSpacing(Ui.dp(this, Ui.SPACING_DP / 2), 1f);
                log.addView(tv);
                shown++;
            }
        }
        body.addView(log);

        // History.
        if (!wf.history.isEmpty()) {
            body.addView(Ui.groupTitle(this, R.drawable.ic_archive,
                    "Lịch sử chạy"));
            LinearLayout hist = Ui.card(this);
            SimpleDateFormat fmt = new SimpleDateFormat("dd/MM HH:mm",
                    Locale.getDefault());
            int shown = 0;
            for (TeamStore.RunRecord r : wf.history) {
                if (shown >= 20) break;
                if (shown > 0) hist.addView(Ui.divider(this));
                int icon = "Hoàn tất".equals(r.outcome)
                        ? R.drawable.ic_check_circle
                        : "Lỗi".equals(r.outcome)
                                ? R.drawable.ic_alert : R.drawable.ic_clock;
                hist.addView(Ui.row(this, icon,
                        r.outcome + " · " + fmt.format(new Date(r.finishedAt)),
                        r.summary, null, null));
                shown++;
            }
            body.addView(hist);
        }
    }

    private boolean addFileRows(LinearLayout card, String kind,
                                List<TeamStore.TeamFile> files, boolean first) {
        for (TeamStore.TeamFile f : files) {
            if (!first) card.addView(Ui.divider(this));
            first = false;
            card.addView(Ui.row(this, R.drawable.ic_file, f.name,
                    kind + " · " + humanSize(f.size), null, null));
        }
        return first;
    }

    private String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        return String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }

    private View actionRow(View left, View right) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, Ui.SPACING_DP), Ui.dp(this, 12), Ui.dp(this, Ui.SPACING_DP));
        row.addView(left, new LinearLayout.LayoutParams(0, Ui.dp(this, Ui.TOUCH_MIN_DP), 1f));
        if (right != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, Ui.dp(this, Ui.TOUCH_MIN_DP), 1f);
            lp.setMargins(Ui.dp(this, Ui.SPACING_DP * 2), 0, 0, 0);
            right.setLayoutParams(lp);
            row.addView(right);
        }
        return row;
    }

    private void refreshNow() {
        lastSignature = signature();
        render();
    }

    private void showReport(TeamStore.Workflow wf) {
        String report = !wf.pendingReport.isEmpty() ? wf.pendingReport
                : wf.lastReport;
        if (report == null || report.isEmpty()) {
            toast("Chưa có báo cáo final. Chạy quy trình tới bước Chốt final trước.");
            return;
        }
        TextView tv = Ui.label(this, report, Ui.FIELD_LABEL_SP, Ui.text(this), false);
        tv.setLineSpacing(Ui.dp(this, Ui.SPACING_DP / 2), 1f);
        tv.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(tv);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 420)));
        List<Ui.Action> actions = new ArrayList<>();
        actions.add(new Ui.Action(R.drawable.ic_copy, "Sao chép",
                false, false, false, () -> {
                    android.content.ClipboardManager cm =
                            (android.content.ClipboardManager)
                                    getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText(
                                "Báo cáo Đội Muse", report));
                        toast("Đã sao chép báo cáo");
                    }
                }));
        actions.add(Ui.cancelAction());
        Ui.sheet(this, R.drawable.ic_eye, "Báo cáo final · " + wf.name,
                null, scroll, actions);
    }

    // ---------- edit screen ----------

    private void startCreate() {
        draft = new TeamStore.Workflow();
        draft.id = System.currentTimeMillis();
        draft.createdAt = System.currentTimeMillis();
        draftIsNew = true;
        // Sensible defaults: first three used accounts as Làm/Kiểm/Chốt.
        List<Store.Account> used = usedAccounts();
        if (used.size() > 0) draft.lam.slot = used.get(0).slot;
        if (used.size() > 1) draft.kiem.slot = used.get(1).slot;
        if (used.size() > 2) draft.chot.slot = used.get(2).slot;
        else if (used.size() > 1) draft.chot.slot = used.get(1).slot;
        screen = SCREEN_EDIT;
        render();
    }

    /** Six built-in token-optimizing workflow templates (1.9.7). */
    private void chooseTemplate() {
        String[] labels = new String[WorkflowTemplates.TEMPLATES.size()];
        int[] icons = new int[labels.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = WorkflowTemplates.TEMPLATES.get(i).name;
            icons[i] = R.drawable.ic_zap;
        }
        Ui.choiceSheet(this, R.drawable.ic_zap, "Workflow mẫu",
                labels, icons, -1, this::showTemplate);
    }

    private List<WorkflowTemplates.AccountInfo> routerAccounts() {
        List<WorkflowTemplates.AccountInfo> out = new ArrayList<>();
        for (Store.Account a : Store.orderedAccounts(this)) {
            if (!a.used()) continue;
            Store.State st = Store.loadState(this, a.slot);
            out.add(new WorkflowTemplates.AccountInfo(a.slot,
                    a.displayName(), true, a.off, false,
                    st.tokenPercent, st.tokenAdditionalPercent,
                    st.tokenAdditionalUnlimited));
        }
        return out;
    }

    /**
     * Template detail: trigger/steps/token-saving/stop, status,
     * token/Off account cards and the router proposal. Router
     * only proposes — roles are filled only when Ha taps
     * "Chị bấm giao việc theo đề xuất" (or picks roles herself).
     */
    private void showTemplate(int which) {
        if (which < 0 || which >= WorkflowTemplates.TEMPLATES.size()) return;
        final WorkflowTemplates.Template t =
                WorkflowTemplates.TEMPLATES.get(which);
        final WorkflowTemplates.RouterResult router =
                WorkflowTemplates.propose(routerAccounts());
        StringBuilder msg = new StringBuilder();
        msg.append("Trạng thái: ")
                .append(WorkflowTemplates.statusLabel("cho-duyet"))
                .append("\nKích hoạt: ").append(t.trigger).append("\n\n");
        for (int i = 0; i < t.steps.size(); i++) {
            msg.append(i + 1).append(". ").append(t.steps.get(i)).append('\n');
        }
        msg.append("\nTiết kiệm token: ").append(t.tokenSaving);
        msg.append("\n\nĐiểm dừng/báo cáo: ").append(t.stop);
        msg.append("\n\nĐề xuất phân vai theo token (chưa giao việc):");
        if (router.proposals.isEmpty()) {
            msg.append("\nChưa có tài khoản phù hợp (còn token, không Off).");
        }
        for (WorkflowTemplates.Proposal pr : router.proposals) {
            msg.append('\n').append(TeamEngine.stepLabel(pr.role))
                    .append(": ").append(pr.account.name)
                    .append(" — ").append(pr.reason);
        }
        for (WorkflowTemplates.Excluded ex : router.excluded) {
            msg.append('\n').append(ex.account.name)
                    .append(" — không đề xuất: ").append(ex.reason)
                    .append(" (").append(WorkflowTemplates.tokenLine(ex.account))
                    .append(')');
        }
        List<Ui.Action> actions = new ArrayList<>();
        actions.add(Ui.primary(R.drawable.ic_check,
                "Chị bấm giao việc theo đề xuất",
                () -> startTemplate(t, router, true)));
        actions.add(new Ui.Action(R.drawable.ic_edit,
                "Tự chọn phân vai", false, false,
                () -> startTemplate(t, router, false)));
        actions.add(Ui.cancelAction());
        ScrollView scroll = new ScrollView(this);
        TextView tv = Ui.label(this, msg.toString(), Ui.SECONDARY_SP,
                Ui.text(this), false);
        tv.setEllipsize(null);
        tv.setLineSpacing(Ui.dp(this, Ui.SPACING_DP / 2), 1f);
        scroll.addView(tv);
        Ui.sheet(this, R.drawable.ic_zap, t.name, null, scroll, actions);
    }

    /** Prefill editor from a template. Roles come from the router
     *  proposal ONLY on Ha's tap (confirmProposal); otherwise the
     *  role slots stay empty for her to pick. Never auto-assign. */
    private void startTemplate(WorkflowTemplates.Template t,
                               WorkflowTemplates.RouterResult router,
                               boolean confirmProposal) {
        startCreate();
        draft.name = t.name;
        draft.task = t.taskText();
        draft.checklist.clear();
        draft.checklist.addAll(t.checklist);
        draft.lam.slot = 0;
        draft.kiem.slot = 0;
        draft.chot.slot = 0;
        if (confirmProposal) {
            for (WorkflowTemplates.Proposal pr : router.proposals) {
                if (TeamEngine.STEP_LAM.equals(pr.role)) {
                    draft.lam.slot = pr.account.slot;
                } else if (TeamEngine.STEP_KIEM.equals(pr.role)) {
                    draft.kiem.slot = pr.account.slot;
                } else if (TeamEngine.STEP_CHOT.equals(pr.role)) {
                    draft.chot.slot = pr.account.slot;
                }
            }
        }
        draft.maxRounds = 2;
        draft.approvalGate = true;
        render();
    }

    private void startEdit(TeamStore.Workflow wf) {
        draft = TeamStore.find(this, wf.id);
        draftIsNew = false;
        screen = SCREEN_EDIT;
        render();
    }

    private void cancelEdit() {
        if (draftIsNew && draft != null) {
            // Drop input files copied for a workflow that was never saved.
            Backup.deleteRecursively(TeamStore.workflowDir(this, draft.id));
        }
        draft = null;
        screen = detailId > 0 && TeamStore.find(this, detailId) != null
                ? SCREEN_DETAIL : SCREEN_LIST;
        refreshNow();
    }

    private List<Store.Account> usedAccounts() {
        List<Store.Account> used = new ArrayList<>();
        for (Store.Account a : Store.orderedAccounts(this)) {
            if (a.used()) used.add(a);
        }
        return used;
    }

    private EditText input(String hint, String value, boolean multiline) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value == null ? "" : value);
        if (multiline) {
            et.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            et.setMinLines(3);
            et.setGravity(Gravity.TOP);
        } else {
            et.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            et.setSingleLine(true);
        }
        return Ui.styleInput(this, et);
    }

    private void renderEdit() {
        final TeamStore.Workflow d = draft;
        if (d == null) {
            screen = SCREEN_LIST;
            renderList();
            return;
        }
        LinearLayout body = page(draftIsNew ? "Tạo quy trình phối hợp"
                : "Sửa quy trình");

        body.addView(Ui.groupTitle(this, R.drawable.ic_note, "Nhiệm vụ"));
        LinearLayout taskCard = Ui.card(this);
        LinearLayout taskPad = padded(taskCard);
        taskPad.addView(Ui.fieldLabel(this, "Tên quy trình"));
        final EditText nameInput = input("Tên quy trình (vd: Báo cáo tuần)",
                d.name, false);
        taskPad.addView(nameInput);
        taskPad.addView(Ui.fieldLabel(this, "Nhiệm vụ cụ thể"));
        final EditText taskInput = input(
                "Nhiệm vụ cụ thể cho đội Muse…", d.task, true);
        taskPad.addView(taskInput);
        body.addView(taskCard);

        body.addView(Ui.groupTitle(this, R.drawable.ic_list,
                "Checklist chất lượng"));
        LinearLayout checklistCard = Ui.card(this);
        LinearLayout checklistPad = padded(checklistCard);
        TextView checklistHint = Ui.label(this,
                "Mỗi dòng một tiêu chí. Muse Kiểm chéo chấm từng mục, "
                        + "chưa đạt sẽ gửi lỗi về Muse Làm sửa.",
                Ui.SECONDARY_SP, Ui.muted(this), false);
        checklistHint.setEllipsize(null);
        checklistHint.setLineSpacing(Ui.dp(this, Ui.SPACING_DP / 2), 1f);
        checklistPad.addView(checklistHint);
        StringBuilder checklistText = new StringBuilder();
        for (String c : d.checklist) checklistText.append(c).append('\n');
        final EditText checklistInput = input(
                "Đủ số liệu\nĐúng mẫu biểu\nKhông lỗi chính tả",
                checklistText.toString().trim(), true);
        checklistPad.addView(checklistInput);
        body.addView(checklistCard);

        body.addView(Ui.groupTitle(this, R.drawable.ic_users, "Phân vai"));
        LinearLayout roles = Ui.card(this);
        roles.addView(roleRow(R.drawable.ic_edit, "Muse Làm", d.lam, false,
                () -> { syncDraft(nameInput, taskInput, checklistInput); pickRole("Chọn Muse Làm", d.lam, false); }));
        roles.addView(Ui.divider(this));
        roles.addView(roleRow(R.drawable.ic_search, "Muse Kiểm chéo", d.kiem,
                false, () -> { syncDraft(nameInput, taskInput, checklistInput); pickRole("Chọn Muse Kiểm chéo", d.kiem, false); }));
        roles.addView(Ui.divider(this));
        roles.addView(roleRow(R.drawable.ic_check_circle, "Muse Chốt final",
                d.chot, false,
                () -> { syncDraft(nameInput, taskInput, checklistInput); pickRole("Chọn Muse Chốt final", d.chot, false); }));
        roles.addView(Ui.divider(this));
        roles.addView(roleRow(R.drawable.ic_send, "Báo cáo gửi tới",
                d.reportDest, true,
                () -> { syncDraft(nameInput, taskInput, checklistInput); pickRole("Chọn nơi nhận báo cáo", d.reportDest, true); }));
        body.addView(roles);

        body.addView(Ui.groupTitle(this, R.drawable.ic_folder, "File đầu vào"));
        LinearLayout files = Ui.card(this);
        if (d.inputFiles.isEmpty()) {
            files.addView(Ui.row(this, R.drawable.ic_info, "Chưa có file đầu vào",
                    "Thêm file để Muse Làm nhận kèm nhiệm vụ", null, null));
        } else {
            for (int i = 0; i < d.inputFiles.size(); i++) {
                final TeamStore.TeamFile f = d.inputFiles.get(i);
                if (i > 0) files.addView(Ui.divider(this));
                files.addView(Ui.row(this, R.drawable.ic_file, f.name,
                        humanSize(f.size),
                        Ui.iconButton(this, R.drawable.ic_trash, "Xoá",
                                Ui.danger(this), v -> {
                                    syncDraft(nameInput, taskInput, checklistInput);
                                    d.inputFiles.remove(f);
                                    TeamStore.deleteTeamFile(this, f);
                                    render();
                                }),
                        null));
            }
        }
        files.addView(actionRow(Ui.iconLabelButton(this, R.drawable.ic_folder,
                "Đính kèm file/ảnh", true, false, v -> {
                    syncDraft(nameInput, taskInput, checklistInput);
                    pickInputFiles();
                }), null));
        body.addView(files);

        body.addView(Ui.groupTitle(this, R.drawable.ic_clock,
                "Lịch đánh thức"));
        LinearLayout schedule = Ui.card(this);
        schedule.addView(Ui.row(this, R.drawable.ic_bell, "Tự đánh thức chạy",
                "Tới giờ tự bắt đầu quy trình", Ui.toggle(this, d.wakeupEnabled,
                        checked -> {
                            syncDraft(nameInput, taskInput, checklistInput);
                            d.wakeupEnabled = checked;
                            render();
                        }), null));
        if (d.wakeupEnabled) {
            schedule.addView(Ui.divider(this));
            schedule.addView(Ui.row(this, R.drawable.ic_clock, "Giờ đánh thức",
                    d.timeLabel(), Ui.valueChevron(this, d.timeLabel()), v -> {
                        syncDraft(nameInput, taskInput, checklistInput);
                        new TimePickerDialog(this, (view, hour, minute) -> {
                            d.hour = hour;
                            d.minute = minute;
                            render();
                        }, d.hour, d.minute, true).show();
                    }));
            schedule.addView(Ui.divider(this));
            View repeatPills = pillRow(
                    new String[]{"Một lần", "Hằng ngày", "T2–T6"},
                    new int[]{R.drawable.ic_calendar, R.drawable.ic_refresh,
                            R.drawable.ic_list},
                    d.repeat, index -> {
                        syncDraft(nameInput, taskInput, checklistInput);
                        d.repeat = index;
                        render();
                    });
            schedule.addView(repeatPills);
            if (d.repeat == TeamEngine.REPEAT_ONCE) {
                schedule.addView(Ui.divider(this));
                String dateLabel = d.dateMillis > 0
                        ? new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                                .format(new Date(d.dateMillis))
                        : "Lần tới theo giờ";
                schedule.addView(Ui.row(this, R.drawable.ic_calendar,
                        "Ngày chạy", dateLabel,
                        Ui.valueChevron(this, dateLabel), v -> {
                            syncDraft(nameInput, taskInput, checklistInput);
                            Calendar cal = Calendar.getInstance();
                            if (d.dateMillis > 0) cal.setTimeInMillis(d.dateMillis);
                            new DatePickerDialog(this, (view, year, month, day) -> {
                                Calendar picked = Calendar.getInstance();
                                picked.set(year, month, day, 0, 0, 0);
                                picked.set(Calendar.MILLISECOND, 0);
                                d.dateMillis = picked.getTimeInMillis();
                                render();
                            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH),
                                    cal.get(Calendar.DAY_OF_MONTH)).show();
                        }));
            }
        }
        body.addView(schedule);

        body.addView(Ui.groupTitle(this, R.drawable.ic_shield,
                "Kiểm soát chất lượng"));
        LinearLayout control = Ui.card(this);
        control.addView(Ui.row(this, R.drawable.ic_shield,
                "Bạn duyệt trước khi gửi ra ngoài",
                "Bật: Chốt final xong chờ bạn duyệt mới gửi báo cáo",
                Ui.toggle(this, d.approvalGate, checked -> {
                    syncDraft(nameInput, taskInput, checklistInput);
                    d.approvalGate = checked;
                }), null));
        control.addView(Ui.divider(this));
        TextView roundsLabel = Ui.label(this, "Số vòng kiểm chéo tối đa",
                Ui.FIELD_LABEL_SP, Ui.muted(this), true);
        roundsLabel.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 8), Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
        control.addView(roundsLabel);
        control.addView(pillRow(new String[]{"1 vòng", "2 vòng", "3 vòng",
                        "4 vòng", "5 vòng"},
                new int[]{R.drawable.ic_refresh, R.drawable.ic_refresh,
                        R.drawable.ic_refresh, R.drawable.ic_refresh,
                        R.drawable.ic_refresh},
                d.maxRounds - 1, index -> {
                    syncDraft(nameInput, taskInput, checklistInput);
                    d.maxRounds = index + 1;
                    render();
                }));
        TextView delayLabel = Ui.label(this, "Nghỉ giữa các bước (phút)",
                Ui.FIELD_LABEL_SP, Ui.muted(this), true);
        delayLabel.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 2), Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
        control.addView(delayLabel);
        int[] delays = {0, 1, 2, 5, 10, 15};
        int delayIndex = 2;
        for (int i = 0; i < delays.length; i++) {
            if (delays[i] == d.delayMinutes) delayIndex = i;
        }
        control.addView(pillRow(new String[]{"0", "1", "2", "5", "10", "15"},
                new int[]{R.drawable.ic_clock, R.drawable.ic_clock,
                        R.drawable.ic_clock, R.drawable.ic_clock,
                        R.drawable.ic_clock, R.drawable.ic_clock},
                delayIndex, index -> {
                    syncDraft(nameInput, taskInput, checklistInput);
                    d.delayMinutes = delays[index];
                    render();
                }));
        body.addView(control);

        LinearLayout saveRow = new LinearLayout(this);
        saveRow.setOrientation(LinearLayout.HORIZONTAL);
        saveRow.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP * 3), Ui.dp(this, Ui.PAGE_MARGIN_DP), 0);
        View cancel = Ui.iconLabelButton(this, R.drawable.ic_x, "Huỷ",
                false, false, v -> cancelEdit());
        saveRow.addView(cancel, new LinearLayout.LayoutParams(
                0, Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP), 1f));
        View save = Ui.iconLabelButton(this, R.drawable.ic_save, "Lưu quy trình",
                true, false, v -> {
                    syncDraft(nameInput, taskInput, checklistInput);
                    String error = TeamStore.saveFromEditor(this, d);
                    if (error != null) {
                        Ui.sheet(this, R.drawable.ic_alert, "Chưa lưu được",
                                error, null,
                                java.util.Collections.singletonList(
                                        new Ui.Action(R.drawable.ic_check,
                                                "Đã hiểu", true, false, null)));
                        return;
                    }
                    detailId = d.id;
                    draft = null;
                    screen = SCREEN_DETAIL;
                    toast("Đã lưu quy trình");
                    refreshNow();
                });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP), 1f);
        slp.setMargins(Ui.dp(this, Ui.SPACING_DP * 2), 0, 0, 0);
        save.setLayoutParams(slp);
        saveRow.addView(save);
        body.addView(saveRow);
    }

    private LinearLayout padded(LinearLayout card) {
        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP), Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 8));
        card.addView(pad);
        return pad;
    }

    private View pillRow(String[] labels, int[] icons, int selected,
                         java.util.function.Consumer<Integer> onPick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, Ui.SPACING_DP), Ui.dp(this, Ui.PAGE_MARGIN_DP), Ui.dp(this, 12));
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            View pill = Ui.pill(this, icons[i], labels[i], index == selected,
                    v -> onPick.accept(index));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMargins(Ui.dp(this, Ui.SPACING_DP * 2), 0, 0, 0);
            pill.setLayoutParams(lp);
            row.addView(pill);
        }
        android.widget.HorizontalScrollView hscroll =
                new android.widget.HorizontalScrollView(this);
        hscroll.setHorizontalScrollBarEnabled(false);
        hscroll.addView(row);
        return hscroll;
    }

    private View roleRow(int icon, String title, TeamStore.Role role,
                         boolean allowNone, Runnable pick) {
        return Ui.row(this, icon, title, roleDetail(role),
                Ui.valueChevron(this, null), v -> pick.run());
    }

    /** Pick the account for a role (1 account = 1 Muse). */
    private void pickRole(String title, TeamStore.Role role, boolean allowNone) {
        List<Store.Account> used = usedAccounts();
        List<String> labels = new ArrayList<>();
        List<Integer> icons = new ArrayList<>();
        if (allowNone) {
            labels.add("Chỉ lưu trong app (không gửi ra ngoài)");
            icons.add(R.drawable.ic_archive);
        }
        for (Store.Account a : used) {
            labels.add(a.displayName());
            icons.add(R.drawable.ic_user);
        }
        if (labels.isEmpty()) {
            toast("Chưa có tài khoản nào được đặt tên. Mở một tài khoản, "
                    + "đăng nhập và đặt tên trước.");
            return;
        }
        int checked = -1;
        int offset = allowNone ? 1 : 0;
        if (allowNone && role.slot <= 0) checked = 0;
        for (int i = 0; i < used.size(); i++) {
            if (used.get(i).slot == role.slot) checked = i + offset;
        }
        int[] iconArr = new int[icons.size()];
        for (int i = 0; i < icons.size(); i++) iconArr[i] = icons.get(i);
        Ui.choiceSheet(this, R.drawable.ic_users, title,
                labels.toArray(new String[0]), iconArr, checked, index -> {
                    if (allowNone && index == 0) {
                        role.slot = 0;
                        role.chatUrl = "";
                        role.chatLabel = "";
                        render();
                        return;
                    }
                    Store.Account picked = used.get(index - offset);
                    role.slot = picked.slot;
                    role.chatUrl = "";
                    role.chatLabel = "";
                    render();
                });
    }

    private void syncDraft(EditText nameInput, EditText taskInput,
                           EditText checklistInput) {
        if (draft == null) return;
        draft.name = nameInput.getText().toString().trim();
        draft.task = taskInput.getText().toString().trim();
        draft.checklist.clear();
        draft.checklist.addAll(TeamEngine.parseChecklist(
                checklistInput.getText().toString()));
    }

    private void pickInputFiles() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(intent, REQ_INPUT_FILES);
        } catch (Exception e) {
            toast("Không mở được trình chọn file");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_INPUT_FILES || resultCode != RESULT_OK
                || data == null || draft == null) {
            return;
        }
        List<android.net.Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        int added = 0;
        for (android.net.Uri uri : uris) {
            TeamStore.TeamFile f = TeamStore.copyInputFile(this, draft.id, uri);
            if (f != null) {
                draft.inputFiles.add(f);
                added++;
            }
        }
        toast(added > 0 ? "Đã thêm " + added + " file đầu vào"
                : "Không thêm được file nào");
        render();
    }
}
