package com.leha.museleha;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Legacy profile records (pre-1.9.16), pure logic, JVM testable.
 * Phone UI is flat since 1.9.16 (no profile grouping); this
 * class remains only to (a) resolve a not-yet-migrated
 * account's effective sandbox for Store.migrateFlatAccounts,
 * which pins it as the account's own config, and (b) carry
 * the app PIN lock + WireGuard record (former default
 * profile, see Store.appLockRecord). Desktop keeps profiles.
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
        // 1.9.16 phone: page tools removed; old saved values
        // are ignored so they can never apply again.
        out.darkPages = false;
        out.noImages = false;
        out.unlockCopy = false;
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
                            ? DEFAULT_NAME : "Legacy";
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
}
