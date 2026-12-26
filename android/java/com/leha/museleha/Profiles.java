package com.leha.museleha;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hồ sơ (sandbox profile) hierarchy (1.9.14), pure logic, JVM
 * testable: Hồ sơ -> nhiều tài khoản -> nhiều thẻ (TabState).
 *
 * Effective sandbox = account override ("Riêng") ?? profile
 * sandbox ("Theo hồ sơ") ?? global default. Accounts in the same
 * profile share the profile defaults; different profiles are
 * fully separate. Each account still keeps its own process +
 * WebView data directory (login/cookies), a profile only supplies
 * shared sandbox defaults.
 *
 * Migration (zero behaviour change): pre-1.9.14 accounts land in
 * the default profile "Mặc định" (global-default sandbox). An
 * account whose stored sandbox differed from the global default
 * keeps it as a private override; an account at defaults
 * inherits, resolving to exactly the same effective config.
 */
public final class Profiles {
    private Profiles() {}

    public static final String DEFAULT_ID = "default";
    public static final String DEFAULT_NAME = "Mặc định";

    public static final class Profile {
        public String id = DEFAULT_ID;
        public String name = DEFAULT_NAME;
        public Sandbox.Config sandbox = new Sandbox.Config();
        /** Encrypted proxy password (profile sandbox), disk only. */
        public String proxyPasswordEnc = "";
        // 1.9.15 profile lock + WireGuard. pinRecord is a PBKDF2
        // hash record (PinLock), never the PIN. wireguardEnc is
        // the .conf encrypted with AndroidKeyStore
        // (SandboxSecrets), never plaintext on disk.
        public String pinRecord = "";
        public boolean pinBiometric = true;
        public int pinFailures = 0;
        public long pinLockedUntilMs = 0;
        public String wireguardEnc = "";
        public String wireguardName = "";
        public boolean locked() { return PinLock.hasRecord(pinRecord); }

        public Profile() {}
        public Profile(String id, String name) {
            this.id = id;
            this.name = name;
        }
        public Profile copy() {
            Profile p = new Profile(id, name);
            p.sandbox = copyConfig(sandbox);
            p.proxyPasswordEnc = proxyPasswordEnc;
            p.pinRecord = pinRecord;
            p.pinBiometric = pinBiometric;
            p.pinFailures = pinFailures;
            p.pinLockedUntilMs = pinLockedUntilMs;
            p.wireguardEnc = wireguardEnc;
            p.wireguardName = wireguardName;
            return p;
        }
    }

    public static Sandbox.Config copyConfig(Sandbox.Config c) {
        Sandbox.Config out = new Sandbox.Config();
        if (c == null) return out;
        out.uaPreset = c.uaPreset;
        out.desktopSite = c.desktopSite;
        out.proxyEnabled = c.proxyEnabled;
        out.proxyType = c.proxyType;
        out.proxyHost = c.proxyHost;
        out.proxyPort = c.proxyPort;
        out.proxyUser = c.proxyUser;
        out.proxyPassword = c.proxyPassword;
        out.blockThirdPartyCookies = c.blockThirdPartyCookies;
        out.doNotTrack = c.doNotTrack;
        out.timezoneId = c.timezoneId;
        out.adBlock = c.adBlock;
        out.adBlockAllowlist = c.adBlockAllowlist;
        out.adBlockUpdateUrl = c.adBlockUpdateUrl;
        out.darkPages = c.darkPages;
        out.noImages = c.noImages;
        out.unlockCopy = c.unlockCopy;
        return out;
    }

    public static boolean isDefaultConfig(Sandbox.Config c) {
        return c == null
                || c.key().equals(new Sandbox.Config().key());
    }

    public static String cleanName(String name) {
        if (name == null) return "";
        String n = name.replaceAll("\\s+", " ").trim();
        return n.length() > 60 ? n.substring(0, 60).trim() : n;
    }

    public static Profile defaultProfile() {
        return new Profile(DEFAULT_ID, DEFAULT_NAME);
    }

    /** Always >=1 profile, default first, ids deduped. */
    public static List<Profile> normalize(List<Profile> raw) {
        List<Profile> out = new ArrayList<>();
        Map<String, Boolean> seen = new LinkedHashMap<>();
        if (raw != null) {
            for (Profile p : raw) {
                if (p == null) continue;
                Profile n = p.copy();
                n.id = n.id == null || n.id.trim().isEmpty()
                        ? DEFAULT_ID : n.id.trim();
                if (n.id.length() > 64) n.id = n.id.substring(0, 64);
                n.name = cleanName(n.name);
                if (n.name.isEmpty()) {
                    n.name = DEFAULT_ID.equals(n.id)
                            ? DEFAULT_NAME : "Hồ sơ";
                }
                if (n.sandbox == null) n.sandbox = new Sandbox.Config();
                if (seen.containsKey(n.id)) continue;
                seen.put(n.id, Boolean.TRUE);
                out.add(n);
            }
        }
        if (!seen.containsKey(DEFAULT_ID)) out.add(0, defaultProfile());
        out.sort((a, b) -> DEFAULT_ID.equals(a.id) ? -1
                : DEFAULT_ID.equals(b.id) ? 1 : 0);
        return out;
    }

    public static Profile byId(List<Profile> profiles, String id) {
        List<Profile> list = normalize(profiles);
        for (Profile p : list) if (p.id.equals(id)) return p;
        return list.get(0);
    }

    public static boolean exists(List<Profile> profiles, String id) {
        if (id == null) return false;
        for (Profile p : normalize(profiles)) {
            if (p.id.equals(id)) return true;
        }
        return false;
    }

    /** Legacy migration decision for one account. */
    public static boolean legacyOverride(Sandbox.Config stored,
                                         Boolean storedFlag) {
        if (storedFlag != null) return storedFlag;
        return !isDefaultConfig(stored);
    }

    public static String migrateProfileId(String stored,
                                          List<Profile> profiles) {
        return exists(profiles, stored) ? stored : DEFAULT_ID;
    }

    /** Effective sandbox: override ?? profile ?? global default. */
    public static Sandbox.Config effective(boolean override,
            Sandbox.Config accountConfig, Profile profile) {
        if (override) return copyConfig(accountConfig);
        if (profile != null) return copyConfig(profile.sandbox);
        return new Sandbox.Config();
    }

    public static String sourceLabel(boolean override) {
        return override ? "Riêng" : "Theo hồ sơ";
    }

    public static final class Result {
        public boolean ok;
        public String error = "";
        public List<Profile> profiles;
        public Profile profile;
        public int moved;
    }

    public static Result create(List<Profile> profiles, String name,
                                String newId) {
        Result r = new Result();
        r.profiles = normalize(profiles);
        String clean = cleanName(name);
        if (clean.isEmpty()) {
            r.error = "Chưa nhập tên hồ sơ.";
            return r;
        }
        for (Profile p : r.profiles) {
            if (p.name.equalsIgnoreCase(clean)) {
                r.error = "Đã có hồ sơ tên này.";
                return r;
            }
        }
        String id = newId == null || newId.trim().isEmpty()
                ? "p" + System.currentTimeMillis() : newId.trim();
        while (exists(r.profiles, id)) id += "x";
        r.profile = new Profile(id, clean);
        r.profiles.add(r.profile);
        r.ok = true;
        return r;
    }

    public static Result rename(List<Profile> profiles, String id,
                                String name) {
        Result r = new Result();
        r.profiles = normalize(profiles);
        String clean = cleanName(name);
        if (clean.isEmpty()) {
            r.error = "Chưa nhập tên hồ sơ.";
            return r;
        }
        if (!exists(r.profiles, id)) {
            r.error = "Không tìm thấy hồ sơ.";
            return r;
        }
        for (Profile p : r.profiles) {
            if (!p.id.equals(id) && p.name.equalsIgnoreCase(clean)) {
                r.error = "Đã có hồ sơ tên này.";
                return r;
            }
        }
        for (Profile p : r.profiles) {
            if (p.id.equals(id)) p.name = clean;
        }
        r.ok = true;
        return r;
    }

    /**
     * Delete a profile: slot->profileId assignments pointing at it
     * move to the default profile. Accounts are NEVER deleted.
     * Returns the updated assignment map in {@code assignmentsOut}.
     */
    public static Result delete(List<Profile> profiles, String id,
            Map<Integer, String> assignments,
            Map<Integer, String> assignmentsOut) {
        Result r = new Result();
        r.profiles = normalize(profiles);
        if (assignmentsOut != null) {
            assignmentsOut.clear();
            if (assignments != null) assignmentsOut.putAll(assignments);
        }
        if (DEFAULT_ID.equals(id)) {
            r.error = "Không xoá được hồ sơ Mặc định.";
            return r;
        }
        if (!exists(r.profiles, id)) {
            r.error = "Không tìm thấy hồ sơ.";
            return r;
        }
        r.profiles.removeIf(p -> p.id.equals(id));
        if (assignmentsOut != null) {
            for (Map.Entry<Integer, String> e
                    : assignmentsOut.entrySet()) {
                if (id.equals(e.getValue())) {
                    e.setValue(DEFAULT_ID);
                    r.moved++;
                }
            }
        }
        r.ok = true;
        return r;
    }

    /** Strip grouping order: profile order, default first. */
    public static Map<String, List<Integer>> groupSlots(
            List<Profile> profiles,
            Map<Integer, String> assignments,
            List<Integer> slotOrder) {
        List<Profile> list = normalize(profiles);
        Map<String, List<Integer>> out = new LinkedHashMap<>();
        for (Profile p : list) out.put(p.id, new ArrayList<>());
        if (slotOrder != null) {
            for (Integer slot : slotOrder) {
                String pid = assignments == null ? null
                        : assignments.get(slot);
                if (!out.containsKey(pid)) pid = DEFAULT_ID;
                out.get(pid).add(slot);
            }
        }
        out.entrySet().removeIf(e -> e.getValue().isEmpty());
        return out;
    }
}
