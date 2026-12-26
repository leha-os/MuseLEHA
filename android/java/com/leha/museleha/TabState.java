package com.leha.museleha;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Tabs within one account (1.9.14), pure logic, JVM testable.
 * Each tab has its own URL/title/history (history lives in its
 * WebView); all tabs share the account login/sandbox/proxy.
 * Cap 8 tabs per account. Restore is lazy: only the active tab
 * is marked loaded, background tabs load on first switch.
 */
public final class TabState {
    private TabState() {}

    public static final int MAX_TABS = 8;
    public static final String CAP_MESSAGE =
            "Đã đủ 8 thẻ cho tài khoản này. Đóng bớt thẻ rồi mở thẻ mới.";
    public static final String HOME_URL = "https://muse.ai/";

    public static final class Tab {
        public String id = "";
        public String url = HOME_URL;
        public String title = "";
        /** Runtime only: WebView created/loaded for this tab. */
        public boolean loaded = false;
        // 1.9.15: pinned tabs sort first and cannot be closed
        // until unpinned; group is a plain label (monochrome UI);
        // incognito tabs are never persisted and use an isolated
        // Chromium profile (Android) / in-memory partition
        // (Desktop), wiped on close/burn.
        public boolean pinned = false;
        public String group = "";
        public boolean incognito = false;

        public Tab() {}
        public Tab(String id, String url, String title) {
            this.id = id == null ? "" : id;
            this.url = validUrl(url);
            this.title = title == null ? "" : title;
        }
        public Tab copy() {
            Tab t = new Tab(id, url, title);
            t.loaded = loaded;
            t.pinned = pinned;
            t.group = group == null ? "" : group;
            t.incognito = incognito;
            return t;
        }
        /** Compact strip label: title, else host, else Muse. */
        public String label() {
            String t = title == null ? "" : title.trim();
            if (!t.isEmpty()) return t;
            String host = hostOf(url);
            return host.isEmpty() ? "Muse" : host;
        }
        public String initial() {
            String l = label().trim();
            return l.isEmpty() ? "M"
                    : l.substring(0, 1).toUpperCase();
        }
    }

    public static String validUrl(String url) {
        String u = url == null ? "" : url.trim();
        if ((u.startsWith("http://") || u.startsWith("https://"))
                && !"about:blank".equals(u)) {
            return u.length() > 2000 ? u.substring(0, 2000) : u;
        }
        return HOME_URL;
    }

    public static String hostOf(String url) {
        try {
            String h = new java.net.URI(validUrl(url)).getHost();
            return h == null ? "" : h;
        } catch (Exception e) {
            return "";
        }
    }

    public static final class State {
        public List<Tab> tabs = new ArrayList<>();
        public String activeId = "";
        public Tab active() {
            for (Tab t : tabs) if (t.id.equals(activeId)) return t;
            return tabs.isEmpty() ? null : tabs.get(0);
        }
        public State copy() {
            State s = new State();
            for (Tab t : tabs) s.tabs.add(t.copy());
            s.activeId = activeId;
            return s;
        }
    }

    private static String freshId(Set<String> seen, int n) {
        String id = "t" + System.currentTimeMillis() + "-" + n;
        while (seen.contains(id)) id += "x";
        return id;
    }

    /**
     * Sanitize persisted tabs: dedupe ids, cap 8 (active kept),
     * guarantee >=1 tab + valid active, lazy-load flags (only the
     * active tab loaded) for restore.
     */
    public static State sanitize(List<Tab> raw, String activeId,
                                 String fallbackUrl) {
        State s = new State();
        Set<String> seen = new LinkedHashSet<>();
        int n = 0;
        if (raw != null) {
            for (Tab t : raw) {
                if (t == null) continue;
                Tab c = t.copy();
                if (c.id == null || c.id.trim().isEmpty()
                        || seen.contains(c.id)) {
                    c.id = freshId(seen, ++n);
                }
                seen.add(c.id);
                c.url = validUrl(c.url);
                if (c.title == null) c.title = "";
                if (c.title.length() > 200) {
                    c.title = c.title.substring(0, 200);
                }
                c.group = c.group == null ? ""
                        : c.group.replaceAll("\\s+", " ").trim();
                if (c.group.length() > 40) {
                    c.group = c.group.substring(0, 40).trim();
                }
                s.tabs.add(c);
            }
        }
        if (s.tabs.size() > MAX_TABS) {
            Tab active = null;
            for (Tab t : s.tabs) {
                if (t.id.equals(activeId)) active = t;
            }
            s.tabs = new ArrayList<>(s.tabs.subList(0, MAX_TABS));
            if (active != null && !s.tabs.contains(active)) {
                s.tabs.set(MAX_TABS - 1, active);
            }
        }
        if (s.tabs.isEmpty()) {
            Tab t = new Tab(freshId(seen, 1),
                    validUrl(fallbackUrl), "");
            s.tabs.add(t);
        }
        s.activeId = s.tabs.get(0).id;
        for (Tab t : s.tabs) {
            if (t.id.equals(activeId)) s.activeId = activeId;
        }
        // Pinned first (stable within each class).
        s.tabs.sort((a, b) -> Boolean.compare(b.pinned, a.pinned));
        for (Tab t : s.tabs) t.loaded = t.id.equals(s.activeId);
        return s;
    }

    /** Tabs that may be written to disk: incognito never persists. */
    public static java.util.List<Tab> persistable(State state) {
        java.util.List<Tab> out = new ArrayList<>();
        if (state != null) {
            for (Tab t : state.tabs) {
                if (!t.incognito) out.add(t.copy());
            }
        }
        return out;
    }

    public static Result addIncognito(State state, String url) {
        Result r = add(state, url);
        if (r.ok && r.tab != null) r.tab.incognito = true;
        return r;
    }

    public static Result setPinned(State state, String tabId,
                                   boolean pinned) {
        Result r = new Result();
        State s = state == null ? sanitize(null, "", HOME_URL)
                : state.copy();
        r.state = s;
        for (Tab t : s.tabs) {
            if (t.id.equals(tabId)) {
                t.pinned = pinned;
                s.tabs.sort((a, b) ->
                        Boolean.compare(b.pinned, a.pinned));
                r.tab = t;
                r.ok = true;
                return r;
            }
        }
        r.error = "Không tìm thấy thẻ.";
        return r;
    }

    public static Result setGroup(State state, String tabId,
                                  String group) {
        Result r = new Result();
        State s = state == null ? sanitize(null, "", HOME_URL)
                : state.copy();
        r.state = s;
        for (Tab t : s.tabs) {
            if (t.id.equals(tabId)) {
                t.group = group == null ? ""
                        : group.replaceAll("\\s+", " ").trim();
                if (t.group.length() > 40) {
                    t.group = t.group.substring(0, 40).trim();
                }
                r.tab = t;
                r.ok = true;
                return r;
            }
        }
        r.error = "Không tìm thấy thẻ.";
        return r;
    }

    /** Distinct group labels in strip order. */
    public static java.util.List<String> groups(State state) {
        java.util.List<String> out = new ArrayList<>();
        if (state != null) {
            for (Tab t : state.tabs) {
                if (t.group != null && !t.group.isEmpty()
                        && !out.contains(t.group)) out.add(t.group);
            }
        }
        return out;
    }

    public static final class Result {
        public boolean ok;
        public String error = "";
        public State state;
        public Tab tab;
    }

    public static Result add(State state, String url) {
        Result r = new Result();
        State s = state == null ? sanitize(null, "", HOME_URL)
                : state.copy();
        r.state = s;
        if (s.tabs.size() >= MAX_TABS) {
            r.error = CAP_MESSAGE;
            return r;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (Tab t : s.tabs) seen.add(t.id);
        Tab t = new Tab(freshId(seen, s.tabs.size() + 1),
                validUrl(url), "");
        t.loaded = true;
        s.tabs.add(t);
        s.activeId = t.id;
        r.tab = t;
        r.ok = true;
        return r;
    }

    public static Result switchTo(State state, String tabId) {
        Result r = new Result();
        State s = state == null ? sanitize(null, "", HOME_URL)
                : state.copy();
        r.state = s;
        for (Tab t : s.tabs) {
            if (t.id.equals(tabId)) {
                s.activeId = tabId;
                t.loaded = true; // first switch loads a lazy tab
                r.tab = t;
                r.ok = true;
                return r;
            }
        }
        r.error = "Không tìm thấy thẻ.";
        return r;
    }

    public static Result close(State state, String tabId) {
        Result r = new Result();
        State s = state == null ? sanitize(null, "", HOME_URL)
                : state.copy();
        r.state = s;
        int idx = -1;
        for (int i = 0; i < s.tabs.size(); i++) {
            if (s.tabs.get(i).id.equals(tabId)) idx = i;
        }
        if (idx < 0) {
            r.error = "Không tìm thấy thẻ.";
            return r;
        }
        if (s.tabs.get(idx).pinned) {
            r.error = "Thẻ đang ghim — bỏ ghim trước khi đóng.";
            return r;
        }
        boolean wasActive = tabId.equals(s.activeId);
        s.tabs.remove(idx);
        if (s.tabs.isEmpty()) {
            Tab t = new Tab(freshId(new LinkedHashSet<>(), 1),
                    HOME_URL, "");
            t.loaded = true;
            s.tabs.add(t);
            s.activeId = t.id;
        } else if (wasActive) {
            Tab next = s.tabs.get(Math.min(idx, s.tabs.size() - 1));
            s.activeId = next.id;
            next.loaded = true;
        }
        r.ok = true;
        return r;
    }

    /** Hibernation: sleep every tab; wake restores active only. */
    public static State sleepAll(State state) {
        State s = state == null ? sanitize(null, "", HOME_URL)
                : state.copy();
        for (Tab t : s.tabs) t.loaded = false;
        return s;
    }

    public static State wake(State state) {
        State s = state == null ? sanitize(null, "", HOME_URL)
                : state.copy();
        for (Tab t : s.tabs) t.loaded = t.id.equals(s.activeId);
        return s;
    }
}