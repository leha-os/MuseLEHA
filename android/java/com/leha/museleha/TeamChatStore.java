package com.leha.museleha;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * One common Team frame on Android (1.8.9): user + every Muse in a
 * single chronological thread list (team-chat.json, atomic + .bak
 * via Store). Sending relays into each target account as a one-off
 * job run immediately through its own process (Scheduler), with the
 * shared-library context pack attached to the prompt. Product /
 * held messages wait for approval in the same frame.
 */
public final class TeamChatStore {
    private TeamChatStore() {}

    public static final class Message {
        public long id;
        public long time;
        public String threadId = "direct";
        public String threadLabel = "Trao đổi chung";
        public String kind = "message"; // message | product | system
        public String fromLabel = "Bạn";
        public int fromSlot;
        public String toLabel = "";
        public String text = "";
        public String fileName = "";
        public String status = "sent"; // sent|awaiting-approval|approved|rejected|failed
        public String detail = "";
        public String targets = ""; // comma slots, for held relay
    }

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), "team-chat.json");
    }

    public static synchronized List<Message> load(Context ctx) {
        List<Message> out = new ArrayList<>();
        JSONObject root = Store.readJson(file(ctx));
        JSONArray arr = root != null ? root.optJSONArray("messages") : null;
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Message m = new Message();
            m.id = o.optLong("id");
            m.time = o.optLong("time");
            m.threadId = o.optString("threadId", "direct");
            m.threadLabel = o.optString("threadLabel", "Trao đổi chung");
            m.kind = o.optString("kind", "message");
            m.fromLabel = o.optString("fromLabel", "Bạn");
            m.fromSlot = o.optInt("fromSlot");
            m.toLabel = o.optString("toLabel", "");
            m.text = o.optString("text", "");
            m.fileName = o.optString("fileName", "");
            m.status = o.optString("status", "sent");
            m.detail = o.optString("detail", "");
            m.targets = o.optString("targets", "");
            out.add(m);
        }
        out.sort((a, b) -> Long.compare(a.time, b.time));
        return out;
    }

    public static synchronized void save(Context ctx, List<Message> list) {
        try {
            JSONArray arr = new JSONArray();
            int from = Math.max(0, list.size() - 300);
            for (int i = from; i < list.size(); i++) {
                Message m = list.get(i);
                JSONObject o = new JSONObject();
                o.put("id", m.id); o.put("time", m.time);
                o.put("threadId", m.threadId);
                o.put("threadLabel", m.threadLabel);
                o.put("kind", m.kind);
                o.put("fromLabel", m.fromLabel);
                o.put("fromSlot", m.fromSlot);
                o.put("toLabel", m.toLabel);
                o.put("text", m.text);
                o.put("fileName", m.fileName);
                o.put("status", m.status);
                o.put("detail", m.detail);
                o.put("targets", m.targets);
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("messages", arr);
            Store.writeJson(file(ctx), root);
        } catch (Exception ignored) {}
    }

    public static synchronized Message add(Context ctx, Message m) {
        if (m.id == 0) m.id = System.currentTimeMillis();
        if (m.time == 0) m.time = System.currentTimeMillis();
        List<Message> list = load(ctx);
        list.add(m);
        save(ctx, list);
        return m;
    }

    public static synchronized void update(Context ctx, long id,
                                           String status, String detail) {
        List<Message> list = load(ctx);
        for (Message m : list) {
            if (m.id == id) { m.status = status; m.detail = detail; }
        }
        save(ctx, list);
    }

    /** Relay text into one account now (one-off job, own process). */
    public static boolean relay(Context ctx, int slot, String text) {
        try {
            Jobs.Job job = new Jobs.Job();
            job.id = System.currentTimeMillis() * 10 + slot;
            job.slot = slot;
            job.prompt = text + LibraryStore.contextPack(ctx);
            job.repeat = Jobs.REPEAT_ONCE;
            job.enabled = true;
            job.targetType = Jobs.TARGET_CURRENT;
            job.createdAt = System.currentTimeMillis();
            job.dateMillis = System.currentTimeMillis();
            Jobs.upsert(ctx, job);
            return Scheduler.startJobService(ctx, job,
                    System.currentTimeMillis(), false, true);
        } catch (Exception e) {
            return false;
        }
    }
}
