package com.leha.museleha;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;

/** Shared knowledge/style library (1.8.7): one approved version for all
 *  accounts, approval gate on by default, history for rollback. The app
 *  sends a context pack with team tasks; it cannot write into a Muse
 *  account's own memory. */
public final class LibraryStore {
    private LibraryStore() {}

    public static JSONObject load(Context ctx) {
        JSONObject o = Store.readJson(new File(ctx.getFilesDir(), "library.json"));
        if (o == null) o = new JSONObject();
        try {
            if (!o.has("version")) o.put("version", 0);
            if (!o.has("approvalGate")) o.put("approvalGate", true);
            if (!o.has("items")) o.put("items", new JSONArray());
            if (!o.has("pending")) o.put("pending", new JSONArray());
            if (!o.has("history")) o.put("history", new JSONArray());
            if (!o.has("style")) o.put("style", new JSONObject());
        } catch (Exception ignored) {}
        return o;
    }

    public static void save(Context ctx, JSONObject o) {
        Store.writeJson(new File(ctx.getFilesDir(), "library.json"), o);
    }

    /** Add an item; goes to pending when the approval gate is on. */
    public static boolean add(Context ctx, String type, String title,
                              String body, String tags) {
        try {
            JSONObject lib = load(ctx);
            JSONObject item = new JSONObject();
            item.put("id", System.currentTimeMillis());
            item.put("type", type);
            item.put("title", title == null ? "" : title.trim());
            item.put("body", body == null ? "" : body.trim());
            item.put("tags", tags == null ? "" : tags.trim());
            item.put("time", System.currentTimeMillis());
            boolean gate = lib.optBoolean("approvalGate", true);
            lib.optJSONArray(gate ? "pending" : "items").put(item);
            if (!gate) bump(lib);
            save(ctx, lib);
            return gate;
        } catch (Exception e) { return false; }
    }

    private static void bump(JSONObject lib) throws Exception {
        JSONArray h = lib.optJSONArray("history");
        JSONObject snap = new JSONObject();
        snap.put("version", lib.optInt("version", 0));
        snap.put("items", new JSONArray(lib.optJSONArray("items").toString()));
        snap.put("style", new JSONObject(lib.optJSONObject("style").toString()));
        snap.put("time", System.currentTimeMillis());
        h.put(snap);
        while (h.length() > 20) h.remove(0);
        lib.put("version", lib.optInt("version", 0) + 1);
    }

    public static void approve(Context ctx, int pendingIndex) {
        try {
            JSONObject lib = load(ctx);
            JSONArray p = lib.optJSONArray("pending");
            if (pendingIndex < 0 || pendingIndex >= p.length()) return;
            JSONObject item = p.optJSONObject(pendingIndex);
            p.remove(pendingIndex);
            lib.optJSONArray("items").put(item);
            bump(lib);
            save(ctx, lib);
        } catch (Exception ignored) {}
    }

    public static void reject(Context ctx, int pendingIndex) {
        try {
            JSONObject lib = load(ctx);
            JSONArray p = lib.optJSONArray("pending");
            if (pendingIndex >= 0 && pendingIndex < p.length()) p.remove(pendingIndex);
            save(ctx, lib);
        } catch (Exception ignored) {}
    }

    public static void deleteItem(Context ctx, int index) {
        try {
            JSONObject lib = load(ctx);
            JSONArray items = lib.optJSONArray("items");
            if (index < 0 || index >= items.length()) return;
            items.remove(index);
            bump(lib);
            save(ctx, lib);
        } catch (Exception ignored) {}
    }

    public static void rollback(Context ctx) {
        try {
            JSONObject lib = load(ctx);
            JSONArray h = lib.optJSONArray("history");
            if (h.length() == 0) return;
            JSONObject snap = h.optJSONObject(h.length() - 1);
            h.remove(h.length() - 1);
            lib.put("items", snap.optJSONArray("items"));
            lib.put("style", snap.optJSONObject("style"));
            lib.put("version", lib.optInt("version", 0) + 1);
            save(ctx, lib);
        } catch (Exception ignored) {}
    }

    public static void setGate(Context ctx, boolean on) {
        try {
            JSONObject lib = load(ctx);
            lib.put("approvalGate", on);
            save(ctx, lib);
        } catch (Exception ignored) {}
    }

    /** Context pack attached to team prompts (approved items only). */
    public static String contextPack(Context ctx) {
        JSONObject lib = load(ctx);
        JSONArray items = lib.optJSONArray("items");
        if (items == null || items.length() == 0) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("\n\n[Thư viện chung MuseLEHA v")
          .append(lib.optInt("version", 0))
          .append(" — kiến thức/phong cách đã duyệt, áp dụng thống nhất]\n");
        for (int i = 0; i < items.length() && sb.length() < 12000; i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            sb.append("- (").append(it.optString("type")).append(") ")
              .append(it.optString("title")).append(": ")
              .append(it.optString("body")).append('\n');
        }
        return sb.toString();
    }
}
