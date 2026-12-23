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

/** Shared library screen (1.8.7): knowledge/style/code/link/file items,
 *  approval gate, version + rollback, context pack for every account. */
public class LibraryActivity extends Activity {
    private static final int REQ_FILE = 7201;
    private static final String[] TYPES = {"Ghi chú", "Phong cách", "Code",
            "Prompt", "Liên kết", "Tài liệu", "Ảnh", "File"};
    private static final String[] TYPE_KEYS = {"note", "style", "code",
            "prompt", "link", "doc", "image", "file"};
    private int typeIndex = 0;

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
        bar.addView(Ui.logo(this, 32));
        TextView t = Ui.label(this, "Thư viện chung", 19, Ui.text(this), true);
        t.setPadding(Ui.dp(this, 10), 0, 0, 0);
        bar.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView intro = Ui.label(this,
                "Cập nhật một lần, mọi Muse nhận cùng một bản đã duyệt "
                + "khi giao việc Đội Muse. Phiên bản " + lib.optInt("version", 0) + ".",
                13.5f, Ui.muted(this), false);
        intro.setPadding(Ui.dp(this, 20), Ui.dp(this, 4), Ui.dp(this, 20), 0);
        body.addView(intro);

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
                    Toast.makeText(this, "Đã quay lại bản trước",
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
                    Toast.makeText(this, pack.isEmpty()
                            ? "Thư viện chưa có mục đã duyệt"
                            : "Đã sao chép gói ngữ cảnh",
                            Toast.LENGTH_SHORT).show();
                }));
        body.addView(gate);

        JSONArray pending = lib.optJSONArray("pending");
        if (pending != null && pending.length() > 0) {
            body.addView(Ui.groupTitle(this, R.drawable.ic_bell,
                    "Chờ duyệt (" + pending.length() + ")"));
            LinearLayout card = Ui.card(this);
            for (int i = 0; i < pending.length(); i++) {
                final int idx = i;
                JSONObject it = pending.optJSONObject(i);
                if (i > 0) card.addView(Ui.divider(this));
                card.addView(Ui.menuRow(this, R.drawable.ic_eye,
                        it.optString("title"), preview(it), v -> {
                            Ui.confirm(this, R.drawable.ic_check_circle,
                                    "Duyệt mục này?", preview(it),
                                    R.drawable.ic_check, "Duyệt", false, () -> {
                                        LibraryStore.approve(this, idx);
                                        render();
                                    });
                        }));
                card.addView(Ui.menuRow(this, R.drawable.ic_x,
                        "Từ chối mục trên", null, v -> {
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
                        Toast.makeText(this, "Nhập tiêu đề hoặc nội dung",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    boolean pendingIt = LibraryStore.add(this,
                            TYPE_KEYS[typeIndex],
                            title.getText().toString(),
                            content.getText().toString(),
                            tags.getText().toString());
                    Toast.makeText(this, pendingIt
                            ? "Đã đưa vào Chờ duyệt"
                            : "Đã đồng bộ cho mọi Muse",
                            Toast.LENGTH_SHORT).show();
                    render();
                });
        LinearLayout saveRow = new LinearLayout(this);
        saveRow.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        saveRow.addView(save, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));
        add.addView(saveRow);
        add.addView(Ui.menuRow(this, R.drawable.ic_file,
                "Thêm file / ảnh / tài liệu", "Mọi định dạng", v -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.setType("*/*");
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    try { startActivityForResult(i, REQ_FILE); }
                    catch (Exception e) {
                        Toast.makeText(this, "Không mở được trình chọn tệp",
                                Toast.LENGTH_SHORT).show();
                    }
                }));
        body.addView(add);

        JSONArray items = lib.optJSONArray("items");
        body.addView(Ui.groupTitle(this, R.drawable.ic_archive,
                "Đã duyệt (" + (items == null ? 0 : items.length()) + ")"));
        if (items == null || items.length() == 0) {
            body.addView(Ui.emptyState(this, R.drawable.ic_archive,
                    "Chưa có mục nào", "Thêm kiến thức hoặc phong cách ở trên.",
                    "Thêm mục", R.drawable.ic_plus, v -> {}));
        } else {
            LinearLayout card = Ui.card(this);
            for (int i = 0; i < items.length(); i++) {
                final int idx = i;
                JSONObject it = items.optJSONObject(i);
                if (i > 0) card.addView(Ui.divider(this));
                card.addView(Ui.menuRow(this, iconFor(it.optString("type")),
                        it.optString("title"), preview(it), v -> {
                            Ui.confirm(this, R.drawable.ic_trash,
                                    "Xoá mục này?", preview(it),
                                    R.drawable.ic_trash, "Xoá", true, () -> {
                                        LibraryStore.deleteItem(this, idx);
                                        render();
                                    });
                        }));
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
        l.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));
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
            Toast.makeText(this, pendingIt ? "Đã đưa vào Chờ duyệt"
                    : "Đã đồng bộ cho mọi Muse", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Không lưu được tệp", Toast.LENGTH_LONG).show();
        }
        render();
    }
}
