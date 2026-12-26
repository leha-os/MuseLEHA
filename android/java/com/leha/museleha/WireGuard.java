package com.leha.museleha;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * WireGuard .conf import/validation (1.9.15), pure logic.
 * Parses [Interface] + [Peer] sections, validates keys (base64,
 * 32 bytes), addresses, AllowedIPs and endpoint. The private key
 * is never shown in summaries/logs; callers store the whole conf
 * encrypted (AndroidKeyStore / Desktop safeStorage).
 *
 * Tunnel reality (honest): a real tunnel needs the native
 * wireguard-go backend (.so per ABI, built with Go+NDK) plus a
 * VpnService. This manual javac/d8 build has no NDK/Go pipeline
 * and vendoring prebuilt native binaries would add several MB
 * and an unverifiable supply chain, so 1.9.15 ships config
 * management + a clearly-labelled NOT-connected VpnService
 * skeleton (MuseVpnService) and Desktop guidance. The UI must
 * never claim "VPN đang bật" from this code.
 */
public final class WireGuard {
    private WireGuard() {}

    public static final class Config {
        public String privateKey = "";
        public String address = "";
        public String dns = "";
        public int mtu = 0;
        public String publicKey = "";
        public String presharedKey = "";
        public String allowedIps = "";
        public String endpoint = "";
        public int persistentKeepalive = 0;
        public String name = "";

        /** Summary safe to display: no private/preshared key. */
        public String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append(endpoint.isEmpty() ? "Chưa có endpoint" : endpoint);
            if (!address.isEmpty()) sb.append(" · ").append(address);
            if (!dns.isEmpty()) sb.append(" · DNS ").append(dns);
            if (!allowedIps.isEmpty()) {
                sb.append(" · AllowedIPs ").append(allowedIps);
            }
            return sb.toString();
        }
    }

    public static final class Result {
        public boolean ok;
        public String error = "";
        public Config config;
    }

    private static boolean validKey(String key) {
        if (key == null) return false;
        String k = key.trim();
        if (k.length() != 44 || !k.endsWith("=")) return false;
        try {
            return Base64.getDecoder().decode(k).length == 32;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean validCidrList(String list, boolean allowBare) {
        if (list == null || list.trim().isEmpty()) return false;
        for (String part : list.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) return false;
            int slash = p.indexOf('/');
            String ip = slash >= 0 ? p.substring(0, slash) : p;
            if (slash < 0 && !allowBare) return false;
            if (slash >= 0) {
                try {
                    int bits = Integer.parseInt(p.substring(slash + 1));
                    int max = ip.contains(":") ? 128 : 32;
                    if (bits < 0 || bits > max) return false;
                } catch (Exception e) {
                    return false;
                }
            }
            if (!validIp(ip)) return false;
        }
        return true;
    }

    static boolean validIp(String ip) {
        if (ip == null || ip.isEmpty()) return false;
        if (ip.contains(":")) {
            if (ip.length() > 45 || ip.contains(":::")) return false;
            int dbl = ip.indexOf("::");
            if (dbl >= 0 && ip.indexOf("::", dbl + 2) >= 0) {
                return false;
            }
            for (String g : ip.split(":", -1)) {
                if (g.isEmpty()) continue;
                if (g.length() > 4
                        || !g.matches("[0-9a-fA-F]+")) return false;
            }
            return ip.contains(":");
        }
        String[] parts = ip.split("\\.");
        if (parts.length != 4) return false;
        for (String p : parts) {
            try {
                int v = Integer.parseInt(p);
                if (v < 0 || v > 255 || p.length() > 3) return false;
            } catch (Exception e) {
                return false;
            }
        }
        return true;
    }

    /** DNS entries: IPs or search-domain hostnames. */
    static boolean validDnsList(String list) {
        if (list == null || list.trim().isEmpty()) return false;
        for (String part : list.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) return false;
            if (!validIp(p) && !p.matches("[A-Za-z0-9._-]+")) {
                return false;
            }
        }
        return true;
    }

    /** Endpoint host:port (host may be hostname, IPv4 or [IPv6]). */
    public static boolean validEndpoint(String endpoint) {
        if (endpoint == null) return false;
        String e = endpoint.trim();
        int colon = e.lastIndexOf(':');
        if (colon <= 0 || colon == e.length() - 1) return false;
        String host = e.substring(0, colon);
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
            if (!validIp(host)) return false;
        } else if (!validIp(host)
                && !host.matches("[A-Za-z0-9._-]+")) {
            return false;
        }
        try {
            int port = Integer.parseInt(e.substring(colon + 1));
            return port >= 1 && port <= 65535;
        } catch (Exception ex) {
            return false;
        }
    }

    /** Parse + validate a .conf text. First error wins, in
     *  Vietnamese, naming the field — never echoing key material. */
    public static Result parse(String text) {
        Result r = new Result();
        Config c = new Config();
        r.config = c;
        if (text == null || text.trim().isEmpty()) {
            r.error = "Chưa có nội dung cấu hình WireGuard.";
            return r;
        }
        if (text.length() > 64 * 1024) {
            r.error = "File cấu hình quá lớn.";
            return r;
        }
        String section = "";
        int peers = 0;
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")
                    || line.startsWith(";")) continue;
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length() - 1)
                        .trim().toLowerCase(Locale.ROOT);
                if (section.equals("peer")) peers++;
                continue;
            }
            int eq = line.indexOf('=');
            if (eq < 0) {
                r.error = "Dòng cấu hình không hợp lệ (thiếu dấu =).";
                return r;
            }
            String key = line.substring(0, eq).trim()
                    .toLowerCase(Locale.ROOT).replace(" ", "");
            String value = line.substring(eq + 1).trim();
            // Strip trailing comment on non-key lines.
            if (!key.contains("key")) {
                int hash = value.indexOf('#');
                if (hash > 0) value = value.substring(0, hash).trim();
            }
            if (section.equals("interface")) {
                switch (key) {
                    case "privatekey": c.privateKey = value; break;
                    case "address": c.address = value; break;
                    case "dns": c.dns = value; break;
                    case "mtu":
                        try { c.mtu = Integer.parseInt(value); }
                        catch (Exception e) { c.mtu = -1; }
                        break;
                    default: break; // ListenPort/Table/etc. ignored
                }
            } else if (section.equals("peer")) {
                if (peers > 1) continue; // first peer wins, noted in UI
                switch (key) {
                    case "publickey": c.publicKey = value; break;
                    case "presharedkey": c.presharedKey = value; break;
                    case "allowedips": c.allowedIps = value; break;
                    case "endpoint": c.endpoint = value; break;
                    case "persistentkeepalive":
                        try {
                            c.persistentKeepalive =
                                    Integer.parseInt(value);
                        } catch (Exception e) {
                            c.persistentKeepalive = -1;
                        }
                        break;
                    default: break;
                }
            }
        }
        if (!validKey(c.privateKey)) {
            r.error = "PrivateKey không hợp lệ (cần khoá WireGuard "
                    + "base64 32 byte).";
            return r;
        }
        if (!validCidrList(c.address, true)) {
            r.error = "Address không hợp lệ (ví dụ 10.0.0.2/32).";
            return r;
        }
        if (!c.dns.isEmpty() && !validDnsList(c.dns)) {
            r.error = "DNS không hợp lệ.";
            return r;
        }
        if (c.mtu < 0 || c.mtu > 9000) {
            r.error = "MTU không hợp lệ.";
            return r;
        }
        if (!validKey(c.publicKey)) {
            r.error = "PublicKey của Peer không hợp lệ.";
            return r;
        }
        if (!c.presharedKey.isEmpty() && !validKey(c.presharedKey)) {
            r.error = "PresharedKey không hợp lệ.";
            return r;
        }
        if (!validCidrList(c.allowedIps, false)) {
            r.error = "AllowedIPs không hợp lệ (ví dụ 0.0.0.0/0, ::/0).";
            return r;
        }
        if (!c.endpoint.isEmpty() && !validEndpoint(c.endpoint)) {
            r.error = "Endpoint không hợp lệ (host:port).";
            return r;
        }
        if (c.persistentKeepalive < 0 || c.persistentKeepalive > 3600) {
            r.error = "PersistentKeepalive không hợp lệ.";
            return r;
        }
        r.ok = true;
        return r;
    }

    /** True when AllowedIPs routes everything (full tunnel). */
    public static boolean isFullTunnel(Config c) {
        if (c == null) return false;
        for (String p : c.allowedIps.split(",")) {
            String t = p.trim();
            if (t.equals("0.0.0.0/0") || t.equals("::/0")) return true;
        }
        return false;
    }

    /** Redacted copy for display/export-preview: keys masked. */
    public static String redact(String text) {
        if (text == null) return "";
        List<String> out = new ArrayList<>();
        for (String line : text.split("\n")) {
            String low = line.toLowerCase(Locale.ROOT);
            if (low.contains("privatekey") || low.contains("presharedkey")) {
                int eq = line.indexOf('=');
                out.add((eq >= 0 ? line.substring(0, eq + 1) : line)
                        + " •••• (đã ẩn)");
            } else {
                out.add(line);
            }
        }
        return String.join("\n", out);
    }

    /** Honest status line used by every UI surface. */
    public static final String NOT_CONNECTED_LABEL =
            "Chưa kết nối VPN — bản này mới lưu cấu hình WireGuard "
            + "mã hoá theo hồ sơ; đường hầm thật cần bản dựng có "
            + "native wireguard-go (chưa có trong bản này).";
}
