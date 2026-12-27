package com.leha.museleha;

import java.util.ArrayList;
import java.util.List;

/** 1.9.16 phone: flat accounts + one page per account.
 *  Legacy profile inheritance logic stays only as the
 *  migration source; effective config is pinned per account. */
public final class ProfilesTabsTest {
    private static int checks = 0;

    private static void ok(boolean cond, String label) {
        checks++;
        if (!cond) throw new AssertionError(label);
    }

    public static void main(String[] args) {
        // Legacy inheritance resolution (migration source).
        List<Profiles.Profile> profiles = new ArrayList<>();
        profiles.add(Profiles.defaultProfile());
        profiles.add(new Profiles.Profile("p1", "Khách A"));
        Profiles.Profile p1 = Profiles.byId(profiles, "p1");
        p1.sandbox.adBlock = true;
        p1.sandbox.proxyEnabled = true;
        p1.sandbox.proxyHost = "p.example.com";
        p1.sandbox.proxyPort = 8080;
        p1.sandbox.proxyUser = "u1";
        p1.sandbox.proxyPassword = "pw1";
        p1.sandbox.uaPreset = Sandbox.UA_FIREFOX_PC;
        p1.sandbox.darkPages = true; // removed page tool
        Sandbox.Config inherit = Profiles.effective(false,
                new Sandbox.Config(), p1);
        ok(inherit.adBlock && "p.example.com".equals(inherit.proxyHost)
                && inherit.proxyPort == 8080
                && "pw1".equals(inherit.proxyPassword),
                "inherited effective config resolved");
        ok(!inherit.darkPages && !inherit.noImages
                && !inherit.unlockCopy,
                "removed page tools never effective");

        // Flat migration pinning: pinned own config == the
        // effective config before flattening, field for field.
        Sandbox.Config pinned = Profiles.copyConfig(inherit);
        Sandbox.Config after = Profiles.effective(true, pinned,
                Profiles.defaultProfile());
        ok(after.key().equals(inherit.key()),
                "flat migration keeps effective config");
        ok(after.adBlock && after.proxyEnabled
                && "p.example.com".equals(after.proxyHost),
                "pinned proxy/adblock survive flattening");

        // Own override already: unchanged by flattening.
        Sandbox.Config ownCfg = new Sandbox.Config();
        ownCfg.adBlock = true;
        ownCfg.timezoneId = "Asia/Saigon";
        Sandbox.Config own = Profiles.effective(true, ownCfg, p1);
        ok(own.adBlock && !own.proxyEnabled
                && "Asia/Saigon".equals(own.timezoneId),
                "own override wins, unchanged");

        // App lock record = default profile record.
        for (Profiles.Profile pr : profiles) {
            if (Profiles.DEFAULT_ID.equals(pr.id)) {
                pr.pinRecord = PinLock.createRecord("1357");
                pr.wireguardEnc = "enc-config";
            }
        }
        Profiles.Profile rec = Profiles.byId(
                Profiles.normalize(profiles), Profiles.DEFAULT_ID);
        ok(rec.locked() && PinLock.verify(rec.pinRecord, "1357"),
                "app PIN record kept from default");
        ok("enc-config".equals(rec.wireguardEnc),
                "app WireGuard record kept from default");

        // One page: saved multi-tab state keeps active page only.
        List<TabState.Tab> saved = new ArrayList<>();
        TabState.Tab t1 = new TabState.Tab("t1",
                "https://muse.ai/a", "A");
        t1.pinned = true; t1.group = "Việc";
        TabState.Tab t2 = new TabState.Tab("t2",
                "https://muse.ai/b", "B");
        t2.incognito = true;
        TabState.Tab t3 = new TabState.Tab("t3",
                "https://muse.ai/c", "C");
        saved.add(t1); saved.add(t2); saved.add(t3);
        TabState.State flat = TabState.sanitize(saved, "t3",
                TabState.HOME_URL);
        ok(flat.tabs.size() == 1
                && "https://muse.ai/c".equals(flat.active().url),
                "migration keeps active page only");
        ok(!flat.active().pinned && flat.active().group.isEmpty()
                && !flat.active().incognito && flat.active().loaded,
                "pin/group/incognito cleared");
        TabState.State first = TabState.sanitize(saved, "gone",
                TabState.HOME_URL);
        ok(first.tabs.size() == 1
                && "https://muse.ai/a".equals(first.active().url),
                "unknown active falls to first page");
        TabState.State empty = TabState.sanitize(null, "",
                TabState.HOME_URL);
        ok(empty.tabs.size() == 1
                && TabState.HOME_URL.equals(empty.active().url),
                "empty state -> home page");
        ok(TabState.persistable(flat).size() == 1,
                "persistable single page");
        TabState.State slept = TabState.sleepAll(flat);
        ok(!slept.active().loaded, "hibernation pauses page");
        ok(TabState.wake(slept).active().loaded,
                "wake restores page");

        System.out.println("ProfilesTabsTest: " + checks
                + " checks passed");
    }
}
