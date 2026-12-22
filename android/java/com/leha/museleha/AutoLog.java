/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Per-account automation log (auto-download, auto-approve, scheduled jobs):
 * filesDir/autolog-accNN.json, newest first, capped. Written by the account
 * process, read by the settings screen in the main process.
 */
public final class AutoLog {
    private static final int MAX_ENTRIES = 200;

    private AutoLog() {}

    public static final class Entry {
        public long time;
        public String type = ""; // download / approve / payment / job / info
        public String text = "";
    }

    private static File file(Context ctx, int slot) {
        return new File(ctx.getFilesDir(), "autolog-" + Store.suffix(slot) + ".json");
    }

    public static synchronized void add(Context ctx, int slot, String type, String text) {
        try {
            List<Entry> entries = load(ctx, slot);
            Entry e = new Entry();
            e.time = System.currentTimeMillis();
            e.type = type;
            e.text = text == null ? "" : (text.length() > 400 ? text.substring(0, 400) : text);
            entries.add(0, e);
            while (entries.size() > MAX_ENTRIES) entries.remove(entries.size() - 1);
            JSONArray arr = new JSONArray();
            for (Entry en : entries) {
                JSONObject o = new JSONObject();
                o.put("time", en.time);
                o.put("type", en.type);
                o.put("text", en.text);
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("entries", arr);
            Store.writeJson(file(ctx, slot), root);
        } catch (Exception ignored) {
        }
    }

    public static List<Entry> load(Context ctx, int slot) {
        List<Entry> out = new ArrayList<>();
        JSONObject root = Store.readJson(file(ctx, slot));
        JSONArray arr = root != null ? root.optJSONArray("entries") : null;
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Entry e = new Entry();
            e.time = o.optLong("time");
            e.type = o.optString("type", "");
            e.text = o.optString("text", "");
            out.add(e);
        }
        return out;
    }

    public static void clear(Context ctx, int slot) {
        file(ctx, slot).delete();
        new File(ctx.getFilesDir(), "dlseen-" + Store.suffix(slot) + ".json").delete();
    }
}
