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
 * Shared vault data (vault.json). One login per service lives in the
 * isolated :vault WebView profile; this file holds only service metadata,
 * approval queue, grants and audit — never passwords or cookies.
 */
public final class VaultStore {
    private VaultStore() {}

    public static final class Service {
        public String id = "";
        public String name = "";
        public String url = "";
        public String note = "";
        public boolean sensitive;
        public boolean loggedIn; // Ha marked after signing in once
        public List<Integer> allowed = new ArrayList<>();
    }

    public static final class Request {
        public String id = "";
        public String serviceId = "";
        public int slot;
        public String task = "";
        public long durationMs;
        public long createdAt;
        public String status = "pending"; // pending|approved|denied
    }

    public static final class Grant {
        public String id = "";
        public String serviceId = "";
        public int slot;
        public String task = "";
        public long expiresAt;
        public boolean revoked;
    }

    public static final class Audit {
        public long time;
        public String text = "";
    }

    public static final class Data {
        public int mainSlot = 1;
        public List<Service> services = new ArrayList<>();
        public List<Request> requests = new ArrayList<>();
        public List<Grant> grants = new ArrayList<>();
        public List<Audit> audit = new ArrayList<>();
    }

    /** Presets: name, url, sensitive(1/0), note. URL editable after adding. */
    public static final String[][] PRESETS = {
            {"GitHub", "https://github.com/login", "0",
                    "Đăng nhập web có thể bị chặn OAuth; dự phòng trình duyệt hệ thống/token."},
            {"Facebook", "https://www.facebook.com/", "0",
                    "Một phiên dùng chung; tránh thao tác tự động hàng loạt."},
            {"Google / Gmail / Drive", "https://mail.google.com/", "0",
                    "Google thường chặn đăng nhập trong WebView; dự phòng trình duyệt hệ thống."},
            {"Cloudflare", "https://dash.cloudflare.com/login", "1",
                    "Bảng điều khiển nhạy cảm: duyệt chặt, mặc định 15 phút."},
            {"aaPanel", "https://127.0.0.1:8888/", "1",
                    "Sửa URL thành địa chỉ aaPanel của bạn. Nhạy cảm: duyệt chặt 15 phút."},
            {"phpMyAdmin", "https://localhost/phpmyadmin/", "1",
                    "Sửa URL thành địa chỉ phpMyAdmin của bạn. Nhạy cảm: duyệt chặt 15 phút."},
            {"Hosting / cPanel", "https://localhost:2083/", "1",
                    "Sửa URL thành cPanel/hosting của bạn. Nhạy cảm: duyệt chặt 15 phút."},
            {"WordPress admin", "https://example.com/wp-admin/", "1",
                    "Sửa URL thành wp-admin của bạn. Nhạy cảm: duyệt chặt 15 phút."},
    };

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), "vault.json");
    }

    public static Data load(Context ctx) {
        Data d = new Data();
        JSONObject root = Store.readJson(file(ctx));
        if (root == null) return d;
        d.mainSlot = root.optInt("mainSlot", 1);
        JSONArray sv = root.optJSONArray("services");
        if (sv != null) for (int i = 0; i < sv.length(); i++) {
            JSONObject o = sv.optJSONObject(i);
            if (o == null) continue;
            Service s = new Service();
            s.id = o.optString("id"); s.name = o.optString("name");
            s.url = o.optString("url"); s.note = o.optString("note");
            s.sensitive = o.optBoolean("sensitive");
            s.loggedIn = o.optBoolean("loggedIn");
            JSONArray al = o.optJSONArray("allowed");
            if (al != null) for (int j = 0; j < al.length(); j++) {
                s.allowed.add(al.optInt(j));
            }
            d.services.add(s);
        }
        JSONArray rq = root.optJSONArray("requests");
        if (rq != null) for (int i = 0; i < rq.length(); i++) {
            JSONObject o = rq.optJSONObject(i);
            if (o == null) continue;
            Request r = new Request();
            r.id = o.optString("id"); r.serviceId = o.optString("serviceId");
            r.slot = o.optInt("slot"); r.task = o.optString("task");
            r.durationMs = o.optLong("durationMs");
            r.createdAt = o.optLong("createdAt");
            r.status = o.optString("status", "pending");
            d.requests.add(r);
        }
        JSONArray gr = root.optJSONArray("grants");
        if (gr != null) for (int i = 0; i < gr.length(); i++) {
            JSONObject o = gr.optJSONObject(i);
            if (o == null) continue;
            Grant g = new Grant();
            g.id = o.optString("id"); g.serviceId = o.optString("serviceId");
            g.slot = o.optInt("slot"); g.task = o.optString("task");
            g.expiresAt = o.optLong("expiresAt");
            g.revoked = o.optBoolean("revoked");
            d.grants.add(g);
        }
        JSONArray au = root.optJSONArray("audit");
        if (au != null) for (int i = 0; i < au.length(); i++) {
            JSONObject o = au.optJSONObject(i);
            if (o == null) continue;
            Audit a = new Audit();
            a.time = o.optLong("time"); a.text = o.optString("text");
            d.audit.add(a);
        }
        return d;
    }

    public static void save(Context ctx, Data d) {
        try {
            JSONObject root = new JSONObject();
            root.put("mainSlot", d.mainSlot);
            JSONArray sv = new JSONArray();
            for (Service s : d.services) {
                JSONObject o = new JSONObject();
                o.put("id", s.id); o.put("name", s.name); o.put("url", s.url);
                o.put("note", s.note); o.put("sensitive", s.sensitive);
                o.put("loggedIn", s.loggedIn);
                JSONArray al = new JSONArray();
                for (int slot : s.allowed) al.put(slot);
                o.put("allowed", al);
                sv.put(o);
            }
            root.put("services", sv);
            JSONArray rq = new JSONArray();
            for (Request r : d.requests) {
                JSONObject o = new JSONObject();
                o.put("id", r.id); o.put("serviceId", r.serviceId);
                o.put("slot", r.slot); o.put("task", r.task);
                o.put("durationMs", r.durationMs);
                o.put("createdAt", r.createdAt); o.put("status", r.status);
                rq.put(o);
            }
            root.put("requests", rq);
            JSONArray gr = new JSONArray();
            for (Grant g : d.grants) {
                JSONObject o = new JSONObject();
                o.put("id", g.id); o.put("serviceId", g.serviceId);
                o.put("slot", g.slot); o.put("task", g.task);
                o.put("expiresAt", g.expiresAt); o.put("revoked", g.revoked);
                gr.put(o);
            }
            root.put("grants", gr);
            JSONArray au = new JSONArray();
            int from = Math.max(0, d.audit.size() - 200);
            for (int i = from; i < d.audit.size(); i++) {
                JSONObject o = new JSONObject();
                o.put("time", d.audit.get(i).time);
                o.put("text", d.audit.get(i).text);
                au.put(o);
            }
            root.put("audit", au);
            Store.writeJson(file(ctx), root);
        } catch (Exception ignored) {
        }
    }

    public static void audit(Data d, String text) {
        Audit a = new Audit();
        a.time = System.currentTimeMillis();
        a.text = text;
        d.audit.add(a);
    }

    /** Delete a connector entirely: service + its requests/grants.
     *  Returns the deleted name, or null when id is unknown. */
    public static String deleteService(Data d, String id) {
        Service s = find(d, id);
        if (s == null) return null;
        String name = s.name;
        d.services.removeIf(x -> x.id.equals(id));
        d.requests.removeIf(r -> r.serviceId.equals(id));
        d.grants.removeIf(g -> g.serviceId.equals(id));
        audit(d, "Xoá kết nối " + name);
        return name;
    }

    /** Drop a deleted Muse slot from connector permissions/queue/grants;
     *  main approver falls back to {@code fallback} (or slot 1). */
    public static void removeSlot(Data d, int slot, int fallback) {
        for (Service s : d.services) s.allowed.remove(Integer.valueOf(slot));
        d.requests.removeIf(r -> r.slot == slot);
        d.grants.removeIf(g -> g.slot == slot);
        if (d.mainSlot == slot) d.mainSlot = fallback > 0 ? fallback : 1;
    }

    public static Service find(Data d, String id) {
        for (Service s : d.services) if (s.id.equals(id)) return s;
        return null;
    }

    public static Grant activeGrant(Data d, String serviceId, int slot) {
        long now = System.currentTimeMillis();
        for (Grant g : d.grants) {
            if (g.serviceId.equals(serviceId) && g.slot == slot
                    && VaultLogic.grantActive(g.expiresAt, g.revoked, now)) {
                return g;
            }
        }
        return null;
    }

    public static String newId() {
        return Long.toString(System.currentTimeMillis(), 36)
                + Integer.toString((int) (Math.random() * 1_000_000), 36);
    }
}
