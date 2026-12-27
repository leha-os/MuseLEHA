package com.leha.museleha;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Shared library screen (1.8.9): logical tabs Kiến thức / Phong
 *  cách / File, search + tag filter, item cards, clear approval
 *  queue, version + rollback, context pack for every account. */
public class LibraryActivity extends Activity {
    private static final int REQ_FILE = 7201;
    private static final String[] TYPES = {"Ghi chú", "Phong cách", "Code",
            "Prompt", "Liên kết", "Tài liệu", "Ảnh", "File"};
    private static final String[] TYPE_KEYS = {"note", "style", "code",
            "prompt", "link", "doc", "image", "file"};
    private int typeIndex = 0;
    private String tab = "knowledge"; // knowledge | style | file
    private String query = "";
    private String tagFilter = "";

    static String categoryOf(String type) {
        if (type == null) return "knowledge";
        switch (type) {
            case "file": case "image": case "doc": case "sheet":
            case "pdf": return "file";
            case "style": case "prompt": return "style";
            default: return "knowledge";
        }
    }
    private boolean matches(JSONObject it) {
        if (!categoryOf(it.optString("type")).equals(tab)) return false;
        if (!tagFilter.isEmpty()
                && !it.optString("tags").toLowerCase()
                        .contains(tagFilter.toLowerCase())) return false;
        if (query.trim().isEmpty()) return true;
        String hay = (it.optString("title") + " " + it.optString("body")
                + " " + it.optString("tags") + " "
                + it.optString("type")).toLowerCase();
        for (String w : query.toLowerCase().trim().split("\\s+")) {
            if (!hay.contains(w)) return false;
        }
        return true;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.applyWindowChrome(this);
        render();
    }

    private void render() {
        JSONObject lib = LibraryStore.load(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 4));
        bar.addView(Ui.iconButton(this, R.drawable.ic_arrow_left, "Quay lại",
                Ui.text(this), v -> finish()));
        bar.addView(Ui.logo(this, 30));
        TextView t = Ui.label(this, "Thư viện chung", Ui.PAGE_TITLE_SP, Ui.text(this), true);
        t.setPadding(Ui.dp(this, 10), 0, 0, 0);
        bar.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, Ui.dp(this, 12));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView intro = Ui.label(this,
                "Cập nhật một lần, mọi Muse nhận cùng một bản đã duyệt "
                + "khi giao việc Đội Muse. Phiên bản " + lib.optInt("version", 0) + ".",
                11f, Ui.subtextColor(this), false);
        intro.setTypeface(Ui.fontLight(this));
        intro.setEllipsize(null);
        intro.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), 0);
        body.addView(intro);

        // Logical tabs with counts.
        JSONArray allItems = lib.optJSONArray("items");
        int[] counts = new int[3];
        if (allItems != null) {
            for (int i = 0; i < allItems.length(); i++) {
                String c = categoryOf(
                        allItems.optJSONObject(i).optString("type"));
                counts["knowledge".equals(c) ? 0
                        : "style".equals(c) ? 1 : 2]++;
            }
        }
        String[][] tabDefs = {{"knowledge", "Kiến thức"},
                {"style", "Phong cách"}, {"file", "File"}};
        int[] tabIcons = {R.drawable.ic_note, R.drawable.ic_palette,
                R.drawable.ic_folder};
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(Ui.dp(this, 12), Ui.dp(this, 8),
                Ui.dp(this, 16), Ui.dp(this, 2));
        for (int i = 0; i < tabDefs.length; i++) {
            final String key = tabDefs[i][0];
            View b = Ui.iconLabelButton(this, tabIcons[i],
                    tabDefs[i][1] + " (" + counts[i] + ")",
                    key.equals(tab), false,
                    v -> { tab = key; render(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, Ui.dp(this, 40), 1f);
            if (i > 0) lp.setMargins(Ui.dp(this, 8), 0, 0, 0);
            tabs.addView(b, lp);
        }
        body.addView(tabs);
        EditText search = input("Tìm tiêu đề, nội dung, thẻ…", false);
        search.setText(query);
        search.setSelection(query.length());
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a,
                    int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a,
                    int b, int d) {}
            @Override public void afterTextChanged(android.text.Editable e) {
                String q = e.toString();
                if (!q.equals(query)) {
                    query = q;
                    search.postDelayed(() -> {
                        if (q.equals(query)) render();
                    }, 450);
                }
            }
        });
        body.addView(pad(search));
        if (!tagFilter.isEmpty()) {
            body.addView(Ui.menuRow(this, R.drawable.ic_x,
                    "Đang lọc thẻ: #" + tagFilter, "Bấm để bỏ lọc",
                    v -> { tagFilter = ""; render(); }));
        }

        body.addView(Ui.groupTitle(this, R.drawable.ic_shield, "Cổng duyệt"));
        LinearLayout gate = Ui.card(this);
        boolean on = lib.optBoolean("approvalGate", true);
        gate.addView(Ui.row(this, R.drawable.ic_check_circle,
                "Duyệt trước khi đồng bộ",
                on ? "Đang bật" : "Đang tắt",
                Ui.toggle(this, on, v -> { LibraryStore.setGate(this, v); render(); }),
                null));
        gate.addView(Ui.divider(this));
        gate.addView(Ui.menuRow(this, R.drawable.ic_restore,
                "Quay lại bản trước", null, v -> {
                    LibraryStore.rollback(this); render();
                    Ui.toast(this, "Đã quay lại bản trước",
                            Toast.LENGTH_SHORT).show();
                }));
        gate.addView(Ui.divider(this));
        gate.addView(Ui.menuRow(this, R.drawable.ic_copy,
                "Sao chép gói ngữ cảnh", null, v -> {
                    ClipboardManager cm = (ClipboardManager)
                            getSystemService(CLIPBOARD_SERVICE);
                    String pack = LibraryStore.contextPack(this);
                    cm.setPrimaryClip(ClipData.newPlainText("MuseLEHA",
                            pack.isEmpty() ? "" : pack));
                    Ui.toast(this, pack.isEmpty()
                            ? "Thư viện chưa có mục đã duyệt"
                            : "Đã sao chép gói ngữ cảnh",
                            Toast.LENGTH_SHORT).show();
                }));
        body.addView(gate);

        JSONArray pending = lib.optJSONArray("pending");
        if (pending != null && pending.length() > 0) {
            body.addView(Ui.groupTitle(this, R.drawable.ic_bell,
                    "Hàng chờ duyệt (" + pending.length() + ") — duyệt mới đồng bộ"));
            LinearLayout card = Ui.card(this);
            for (int i = 0; i < pending.length(); i++) {
                final int idx = i;
                JSONObject it = pending.optJSONObject(i);
                if (i > 0) card.addView(Ui.divider(this));
                card.addView(Ui.menuRow(this, R.drawable.ic_eye,
                        it.optString("title"),
                        "Chờ duyệt · " + preview(it), v -> {
                            Ui.confirm(this, R.drawable.ic_check_circle,
                                    "Duyệt mục này?", preview(it),
                                    R.drawable.ic_check, "Duyệt", false, () -> {
                                        LibraryStore.approve(this, idx);
                                        render();
                                    });
                        }));
                card.addView(Ui.menuRow(this, R.drawable.ic_x,
                        "Từ chối mục trên (không đồng bộ)", null, v -> {
                            LibraryStore.reject(this, idx); render();
                        }));
            }
            body.addView(card);
        }

        body.addView(Ui.groupTitle(this, R.drawable.ic_plus, "Thêm mục"));
        LinearLayout add = Ui.card(this);
        add.addView(Ui.row(this, R.drawable.ic_list, "Loại nội dung", null,
                Ui.valueChevron(this, TYPES[typeIndex]), v -> {
                    int[] icons = new int[TYPES.length];
                    java.util.Arrays.fill(icons, R.drawable.ic_list);
                    Ui.choiceSheet(this, R.drawable.ic_list, "Loại nội dung",
                            TYPES, icons, typeIndex, which -> {
                                typeIndex = which; render();
                            });
                }));
        EditText title = input("Tiêu đề", false);
        EditText content = input("Nội dung / liên kết / code / phong cách", true);
        EditText tags = input("Thẻ (tuỳ chọn)", false);
        add.addView(pad(title)); add.addView(pad(content)); add.addView(pad(tags));
        View save = Ui.iconLabelButton(this, R.drawable.ic_check,
                "Lưu vào thư viện", true, false, v -> {
                    if (title.getText().toString().trim().isEmpty()
                            && content.getText().toString().trim().isEmpty()) {
                        Ui.toast(this, "Nhập tiêu đề hoặc nội dung",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    boolean pendingIt = LibraryStore.add(this,
                            TYPE_KEYS[typeIndex],
                            title.getText().toString(),
                            content.getText().toString(),
                            tags.getText().toString());
                    Ui.toast(this, pendingIt
                            ? "Đã đưa vào Chờ duyệt"
                            : "Đã đồng bộ cho mọi Muse",
                            Toast.LENGTH_SHORT).show();
                    render();
                });
        LinearLayout saveRow = new LinearLayout(this);
        saveRow.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        saveRow.addView(save, new LinearLayout.LayoutParams(0, Ui.dp(this, Ui.PRIMARY_BUTTON_HEIGHT_DP), 1f));
        add.addView(saveRow);
        add.addView(Ui.menuRow(this, R.drawable.ic_file,
                "Thêm file / ảnh / tài liệu", "Mọi định dạng", v -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.setType("*/*");
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    try { startActivityForResult(i, REQ_FILE); }
                    catch (Exception e) {
                        Ui.toast(this, "Không mở được trình chọn tệp",
                                Toast.LENGTH_SHORT).show();
                    }
                }));
        body.addView(add);

        JSONArray items = lib.optJSONArray("items");
        int shown = 0;
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                if (matches(items.optJSONObject(i))) shown++;
            }
        }
        body.addView(Ui.groupTitle(this, R.drawable.ic_archive,
                "Đã duyệt · " + shown + " mục"));
        if (shown == 0) {
            body.addView(Ui.emptyState(this, R.drawable.ic_archive,
                    "Chưa có mục nào ở đây",
                    query.isEmpty() && tagFilter.isEmpty()
                            ? "Thêm mục đầu tiên ở khung Thêm mục."
                            : "Không khớp tìm kiếm/thẻ đang chọn.",
                    "Thêm mục", R.drawable.ic_plus, v -> {}));
        } else {
            LinearLayout card = Ui.card(this);
            boolean first = true;
            for (int i = 0; i < items.length(); i++) {
                final int idx = i;
                JSONObject it = items.optJSONObject(i);
                if (!matches(it)) continue;
                if (!first) card.addView(Ui.divider(this));
                first = false;
                String itemTags = it.optString("tags");
                card.addView(Ui.menuRow(this, iconFor(it.optString("type")),
                        it.optString("title"),
                        preview(it) + (itemTags.isEmpty() ? "" : " · #" + itemTags),
                        v -> {
                            Ui.confirm(this, R.drawable.ic_trash,
                                    "Xoá mục này?", preview(it),
                                    R.drawable.ic_trash, "Xoá", true, () -> {
                                        LibraryStore.deleteItem(this, idx);
                                        render();
                                    });
                        }));
                if (!itemTags.isEmpty()) {
                    String firstTag = itemTags.split("[,;#]")[0].trim();
                    if (!firstTag.isEmpty()) {
                        card.addView(Ui.menuRow(this, R.drawable.ic_search,
                                "Lọc theo thẻ #" + firstTag, null,
                                v -> { tagFilter = firstTag; render(); }));
                    }
                }
            }
            body.addView(card);
        }
        setContentView(root);
    }

    private String preview(JSONObject it) {
        String b = it.optString("body");
        String s = it.optString("type") + " · "
                + (b.length() > 90 ? b.substring(0, 90) + "…" : b);
        return s;
    }

    private int iconFor(String type) {
        switch (type) {
            case "image": return R.drawable.ic_image;
            case "link": return R.drawable.ic_link;
            case "code": return R.drawable.ic_list;
            case "style": return R.drawable.ic_palette;
            default: return R.drawable.ic_file;
        }
    }

    private EditText input(String hint, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(!multi);
        if (multi) e.setMinLines(3);
        Ui.styleInput(this, e);
        return e;
    }

    private View pad(View v) {
        LinearLayout l = new LinearLayout(this);
        l.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        l.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return l;
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_FILE || res != RESULT_OK || data == null
                || data.getData() == null) return;
        Uri uri = data.getData();
        String name = "file";
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0 && c.getString(i) != null) name = c.getString(i);
            }
        } catch (Exception ignored) {}
        try {
            File dir = new File(getFilesDir(), "library");
            dir.mkdirs();
            File dest = new File(dir, System.currentTimeMillis() + "-" + name);
            try (InputStream in = getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[8192]; int n;
                while (in != null && (n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            String lower = name.toLowerCase();
            String type = lower.matches(".*\\.(png|jpg|jpeg|gif|webp)$")
                    ? "image" : lower.endsWith(".pdf") ? "pdf"
                    : lower.matches(".*\\.(xls|xlsx|csv)$") ? "sheet" : "file";
            boolean pendingIt = LibraryStore.add(this, type, name,
                    "File trong thư viện: " + dest.getName(), "");
            Ui.toast(this, pendingIt ? "Đã đưa vào Chờ duyệt"
                    : "Đã đồng bộ cho mọi Muse", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Ui.toast(this, "Không lưu được tệp", Toast.LENGTH_LONG).show();
        }
        render();
    }
}
