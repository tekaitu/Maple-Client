package dev.mapleclient.core.social;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Pure Java 8 canonical multiplayer server tracker.
 * <p>
 * Preserves recognized network identity (for example {@code mc.hypixel.net}) across internal
 * proxy/backend sub-node hops (private IPs, internal hostnames, or sub-nodes of the same
 * recognized network) while clearing promptly on disconnect/menu return or switching when joining
 * a different standalone server.
 */
public final class CanonicalServerTracker {
    private static final List<String> RECOGNIZED_APEX = Collections.unmodifiableList(Arrays.asList(
        "hypixel.net",
        "minemen.club",
        "lunar.gg",
        "cubecraft.net",
        "playhive.com",
        "hivemc.com",
        "mineplex.com",
        "wynncraft.com",
        "mccisland.net",
        "hoplite.gg",
        "donutsmp.net",
        "2b2t.org",
        "purpleprison.net",
        "tubnet.gg",
        "pvplegacy.net",
        "mcpvp.club",
        "gommehd.net",
        "stray.gg",
        "bedwarspractice.club",
        "cytooxien.de"
    ));

    private String canonicalServer;
    private String recognizedApex;

    public synchronized String canonicalServer() {
        return canonicalServer;
    }

    /** Human-readable server location or "In Menu" when not connected to a multiplayer server. */
    public synchronized String displayLocation() {
        return canonicalServer != null && !canonicalServer.isEmpty() ? canonicalServer : "In Menu";
    }

    public synchronized void reset() {
        canonicalServer = null;
        recognizedApex = null;
    }

    /**
     * Resolves the server address to report to the Launcher/platform for the current tick.
     *
     * @param rawServerAddress raw server address reported by Minecraft ({@code null} or blank when disconnected)
     * @return canonical normalized address or {@code null} when not in a multiplayer server
     */
    public synchronized String resolveTransition(String rawServerAddress) {
        String normalized = normalizeServerAddress(rawServerAddress);
        if (normalized == null) {
            canonicalServer = null;
            recognizedApex = null;
            return null;
        }

        String host = extractHost(normalized);
        String nextApex = recognizedApexForHost(host);

        if (canonicalServer != null && recognizedApex != null) {
            if (nextApex != null) {
                if (nextApex.equals(recognizedApex)) {
                    // Stay on canonical network entry address during proxy shard hops.
                    return canonicalServer;
                }
                canonicalServer = normalized;
                recognizedApex = nextApex;
                return canonicalServer;
            }
            if (isProxySubNodeHost(host, recognizedApex)) {
                return canonicalServer;
            }
        }

        canonicalServer = normalized;
        recognizedApex = nextApex;
        return canonicalServer;
    }

    public static String normalizeServerAddress(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > 255) return null;
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("minecraft://")) {
            trimmed = trimmed.substring("minecraft://".length()).trim();
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty() || trimmed.indexOf("..") >= 0) return null;
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (Character.isWhitespace(ch) || ch < 0x20 || ch == 0x7F) return null;
        }

        int slash = trimmed.indexOf('/');
        if (slash >= 0) {
            if (trimmed.indexOf('/', slash + 1) >= 0) return null;
            String left = trimmed.substring(0, slash);
            String right = trimmed.substring(slash + 1);
            if (left.isEmpty()) {
                trimmed = right;
            } else {
                int colon = right.lastIndexOf(':');
                String portPart = colon >= 0 ? right.substring(colon + 1) : "";
                if (left.indexOf(':') < 0 && isDigits(portPart)) {
                    int p = parsePort(portPart);
                    if (p > 0) {
                        trimmed = left + ":" + p;
                    } else {
                        trimmed = left;
                    }
                } else {
                    trimmed = left;
                }
            }
        }

        if (trimmed.startsWith("[")) {
            int end = trimmed.indexOf(']');
            if (end <= 1) return null;
            String inner = trimmed.substring(1, end).toLowerCase(Locale.ROOT);
            String rest = trimmed.substring(end + 1);
            if (rest.isEmpty()) {
                return "[" + inner + "]";
            }
            if (!rest.startsWith(":")) return null;
            int port = parsePort(rest.substring(1));
            if (port <= 0) return null;
            return "[" + inner + "]:" + port;
        }

        int firstColon = trimmed.indexOf(':');
        int lastColon = trimmed.lastIndexOf(':');
        String hostPart = trimmed;
        int port = -1;
        if (firstColon >= 0) {
            if (firstColon != lastColon) {
                // Bare IPv6
                return trimmed.toLowerCase(Locale.ROOT);
            }
            hostPart = trimmed.substring(0, lastColon);
            port = parsePort(trimmed.substring(lastColon + 1));
            if (port <= 0) return null;
        }

        while (hostPart.endsWith(".")) {
            hostPart = hostPart.substring(0, hostPart.length() - 1);
        }
        hostPart = hostPart.toLowerCase(Locale.ROOT);
        if (hostPart.isEmpty()) return null;
        if (port > 0) {
            return hostPart + ":" + port;
        }
        return hostPart;
    }

    public static String recognizedApexForHost(String host) {
        if (host == null || host.isEmpty()) return null;
        String bare = stripBrackets(host).toLowerCase(Locale.ROOT);
        for (String apex : RECOGNIZED_APEX) {
            if (bare.equals(apex) || bare.endsWith("." + apex)) {
                return apex;
            }
        }
        return null;
    }

    public static boolean isProxySubNodeHost(String host, String canonicalApex) {
        if (host == null || host.isEmpty()) return false;
        String bare = stripBrackets(host).toLowerCase(Locale.ROOT);
        if (isPrivateOrLocalHost(bare) || isValidIpv4(bare) || bare.indexOf(':') >= 0) {
            return true;
        }
        if (bare.endsWith(".internal") || bare.endsWith(".lan") || bare.endsWith(".home")) {
            return true;
        }
        if (canonicalApex != null && !canonicalApex.isEmpty()) {
            return bare.equals(canonicalApex) || bare.endsWith("." + canonicalApex);
        }
        return false;
    }

    public static boolean isPrivateOrLocalHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String bare = stripBrackets(host).toLowerCase(Locale.ROOT);
        if ("localhost".equals(bare) || bare.endsWith(".local") || "::1".equals(bare) || "::".equals(bare)) {
            return true;
        }
        if (!isValidIpv4(bare)) return false;
        String[] parts = bare.split("\\.");
        int a = Integer.parseInt(parts[0]);
        int b = Integer.parseInt(parts[1]);
        return a == 127
            || a == 10
            || a == 0
            || (a == 172 && b >= 16 && b <= 31)
            || (a == 192 && b == 168)
            || (a == 169 && b == 254);
    }

    private static String extractHost(String normalized) {
        if (normalized.startsWith("[")) {
            int end = normalized.indexOf(']');
            return end > 1 ? normalized.substring(0, end + 1) : normalized;
        }
        int firstColon = normalized.indexOf(':');
        int lastColon = normalized.lastIndexOf(':');
        if (firstColon >= 0 && firstColon == lastColon) {
            return normalized.substring(0, lastColon);
        }
        return normalized;
    }

    private static String stripBrackets(String host) {
        if (host.startsWith("[") && host.endsWith("]") && host.length() > 2) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }

    private static boolean isValidIpv4(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return false;
        for (String p : parts) {
            if (!isDigits(p) || p.length() > 3) return false;
            int v = Integer.parseInt(p);
            if (v < 0 || v > 255) return false;
        }
        return true;
    }

    private static boolean isDigits(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    private static int parsePort(String s) {
        if (!isDigits(s) || s.length() > 5) return -1;
        int port = Integer.parseInt(s);
        return (port >= 1 && port <= 65535) ? port : -1;
    }
}
