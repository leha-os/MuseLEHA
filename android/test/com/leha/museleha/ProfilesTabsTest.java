package com.leha.museleha;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 1.9.14 Hồ sơ hierarchy + tabs within an account (pure logic). */
public final class ProfilesTabsTest {
    private static int checks = 0;

    private static void ok(boolean cond, String label) {
        checks++;
        if (!cond) throw new AssertionError(label);
    }

    public static void main(String[] args) {
        // Migration: legacy custom sandbox -> Riêng, default -> Theo.
        Sandbox.Config custom = new Sandbox.Config();
        custom.adBlock = true;
        custom.uaPreset = Sandbox.UA_FIREFOX_PC;
        ok(Profiles.legacyOverride(custom, null),
                "custom legacy sandbox becomes override");
        ok(!Profiles.legacyOverride(new Sandbox.Config(), null),
                "default legacy sandbox inherits");
        ok(!Profiles.legacyOverride(custom, Boolean.FALSE),
                "stored flag wins");
        ok(Profiles.DEFAULT_ID.equals(
                Profiles.migrateProfileId("gone", null)),
                "orphan profile id falls to Mặc định");

        // Inheritance: override ?? profile ?? global default.
        Profiles.Result created = Profiles.create(null, "Khách A", "p1");
        ok(created.ok, "create profile");
        List<Profiles.Profile> profiles = created.profiles;
        Profiles.Profile p1 = Profiles.byId(profiles, "p1");
        p1.sandbox.adBlock = true;
        p1.sandbox.proxyEnabled = true;
        p1.sandbox.proxyHost = "p.example.com";
        p1.sandbox.proxyPort = 8080;
        Sandbox.Config inherit = Profiles.effective(false,
                new Sandbox.Config(), p1);
        ok(inherit.adBlock && "p.example.com".equals(inherit.proxyHost),
                "Theo hồ sơ inherits profile sandbox");
        Sandbox.Config ownCfg = new Sandbox.Config();
        ownCfg.darkPages = true;
        Sandbox.Config own = Profiles.effective(true, ownCfg, p1);
        ok(own.darkPages && !own.adBlock && !own.proxyEnabled,
                "Riêng override wins over profile");
        ok(Profiles.isDefaultConfig(
                Profiles.effective(false, ownCfg, null)),
                "no profile -> global default");
        ok("Theo hồ sơ".equals(Profiles.sourceLabel(false))
                && "Riêng".equals(Profiles.sourceLabel(true)),
                "source labels");

        // Create/rename validation.
        ok(!Profiles.create(profiles, "khách a", "p2").ok,
                "duplicate name rejected");
        ok(!Profiles.create(profiles, "  ", "p2").ok,
                "blank name rejected");
        Profiles.Result renamed = Profiles.rename(profiles, "p1",
                "Khách Một");
        ok(renamed.ok && "Khách Một".equals(
                Profiles.byId(renamed.profiles, "p1").name),
                "rename profile");
        profiles = renamed.profiles;

        // Delete profile reassigns accounts, never deletes them.
        Map<Integer, String> assign = new LinkedHashMap<>();
        assign.put(1, "p1");
        assign.put(2, "p1");
        assign.put(3, Profiles.DEFAULT_ID);
        Map<Integer, String> out = new LinkedHashMap<>();
        Profiles.Result del = Profiles.delete(profiles, "p1",
                assign, out);
        ok(del.ok && del.moved == 2, "delete moves 2 accounts");
        ok(out.size() == 3
                && out.values().stream().allMatch(
                        Profiles.DEFAULT_ID::equals),
                "all accounts in Mặc định after delete");
        ok(!Profiles.delete(del.profiles, Profiles.DEFAULT_ID,
                out, new LinkedHashMap<>()).ok,
                "default profile cannot be deleted");

        // Strip grouping.
        Profiles.Result c2 = Profiles.create(del.profiles,
                "Nhóm 2", "p9");
        Map<Integer, String> assign2 = new LinkedHashMap<>();
        assign2.put(1, "p9");
        assign2.put(2, Profiles.DEFAULT_ID);
        assign2.put(3, "p9");
        List<Integer> order = new ArrayList<>();
        order.add(1); order.add(2); order.add(3);
        Map<String, List<Integer>> groups = Profiles.groupSlots(
                c2.profiles, assign2, order);
        ok(groups.size() == 2, "two strip groups");
        ok(groups.keySet().iterator().next()
                .equals(Profiles.DEFAULT_ID), "Mặc định group first");
        ok(groups.get("p9").size() == 2, "profile group members");

        // Tabs: add/switch/close/cap/lazy restore/sleep-wake.
        TabState.State state = TabState.sanitize(null, "",
                TabState.HOME_URL);
        ok(state.tabs.size() == 1 && state.tabs.get(0).loaded,
                "one loaded tab at start");
        for (int i = 0; i < 7; i++) {
            TabState.Result r = TabState.add(state,
                    "https://muse.ai/" + i);
            ok(r.ok, "add tab " + i);
            state = r.state;
        }
        ok(state.tabs.size() == TabState.MAX_TABS, "8 tabs");
        TabState.Result capped = TabState.add(state,
                "https://muse.ai/x");
        ok(!capped.ok && capped.error.contains("8 thẻ"),
                "cap message at 8");
        ok(capped.state.tabs.size() == 8, "cap keeps 8");
        // Restore lazy: sanitize marks only active loaded.
        TabState.State restored = TabState.sanitize(state.tabs,
                state.activeId, TabState.HOME_URL);
        long loaded = restored.tabs.stream()
                .filter(t -> t.loaded).count();
        ok(loaded == 1 && restored.active().loaded,
                "lazy restore loads active only");
        TabState.Tab bg = null;
        for (TabState.Tab t : restored.tabs) {
            if (!t.loaded) { bg = t; break; }
        }
        TabState.Result sw = TabState.switchTo(restored, bg.id);
        ok(sw.ok && sw.state.active().loaded
                && sw.state.activeId.equals(bg.id),
                "switch loads lazy tab");
        TabState.Result cl = TabState.close(sw.state, bg.id);
        ok(cl.ok && cl.state.tabs.size() == 7
                && cl.state.active().loaded,
                "close active activates neighbour loaded");
        // Sleep all / wake active only.
        TabState.State slept = TabState.sleepAll(cl.state);
        ok(slept.tabs.stream().noneMatch(t -> t.loaded),
                "hibernation sleeps all tabs");
        TabState.State woke = TabState.wake(slept);
        ok(woke.tabs.stream().filter(t -> t.loaded).count() == 1
                && woke.active().loaded,
                "wake restores active tab only");
        // Over-cap persisted list trimmed, active kept.
        List<TabState.Tab> many = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            many.add(new TabState.Tab("t" + i,
                    "https://muse.ai/" + i, ""));
        }
        TabState.State trimmed = TabState.sanitize(many, "t11",
                TabState.HOME_URL);
        ok(trimmed.tabs.size() == 8
                && "t11".equals(trimmed.activeId),
                "trim to 8 keeping active");
        // Closing last tab yields fresh home tab.
        List<TabState.Tab> one = new ArrayList<>();
        one.add(new TabState.Tab("only", "https://muse.ai/a", ""));
        TabState.State single = TabState.sanitize(one, "only",
                TabState.HOME_URL);
        TabState.Result last = TabState.close(single, "only");
        ok(last.ok && last.state.tabs.size() == 1
                && TabState.HOME_URL.equals(
                        last.state.tabs.get(0).url),
                "last close -> fresh home tab");

        System.out.println("ProfilesTabsTest: " + checks
                + " checks passed");
    }
}
