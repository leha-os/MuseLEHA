package com.leha.museleha;

import java.util.ArrayList;
import java.util.List;

/**
 * Single page per account on phone (1.9.16), pure logic, JVM
 * testable. The multi-tab strip, tab groups/pin and incognito
 * tabs were removed from Android at the owner's request; the
 * Desktop app keeps its own tab implementation.
 *
 * This class now only carries the account's one current page
 * (URL/title) so saved 1.9.15 state migrates safely: sanitize()
 * keeps the previously active tab (else the first), drops every
 * other saved tab, and clears pin/group/incognito flags. The
 * on-disk JSON shape in Store is unchanged (a one-entry list),
 * so older/newer builds can still read it.
 */
public final class TabState {
    private TabState() {}

    public static final String HOME_URL = "https://muse.ai/";

    public static final class Tab {
        public String id = "";
        public String url = HOME_URL;
        public String title = "";
        /** Runtime only: WebView created/loaded for this page. */
        public boolean loaded = false;
        // Kept only so 1.9.15 saved JSON round-trips; always
        // cleared by sanitize() and never shown on phone.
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
    }

    public static String validUrl(String url) {
        String u = url == null ? "" : url.trim();
        if ((u.startsWith("http://") || u.startsWith("https://"))
                && !"about:blank".equals(u)) {
            return u.length() > 2000 ? u.substring(0, 2000) : u;
        }
        return HOME_URL;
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

    /**
     * Migration + sanitize: keep exactly one page — the saved
     * active tab when present, else the first saved tab, else
     * the fallback URL. Extra saved tabs are ignored safely.
     */
    public static State sanitize(List<Tab> raw, String activeId,
                                 String fallbackUrl) {
        State s = new State();
        Tab keep = null;
        if (raw != null) {
            for (Tab t : raw) {
                if (t != null && t.id != null
                        && t.id.equals(activeId)) {
                    keep = t;
                    break;
                }
            }
            if (keep == null) {
                for (Tab t : raw) {
                    if (t != null) { keep = t; break; }
                }
            }
        }
        Tab page = keep == null
                ? new Tab("t-page", validUrl(fallbackUrl), "")
                : keep.copy();
        if (page.id == null || page.id.trim().isEmpty()) {
            page.id = "t-page";
        }
        page.url = validUrl(page.url);
        if (page.title == null) page.title = "";
        if (page.title.length() > 200) {
            page.title = page.title.substring(0, 200);
        }
        page.pinned = false;
        page.group = "";
        page.incognito = false;
        page.loaded = true;
        s.tabs.add(page);
        s.activeId = page.id;
        return s;
    }

    /** The single page, as a list for Store's JSON writer. */
    public static List<Tab> persistable(State state) {
        List<Tab> out = new ArrayList<>();
        if (state != null && state.active() != null) {
            out.add(state.active().copy());
        }
        return out;
    }

    /** Hibernation: pause the account page; wake restores it. */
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
