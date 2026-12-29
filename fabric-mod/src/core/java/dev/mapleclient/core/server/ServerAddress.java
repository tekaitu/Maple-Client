package dev.mapleclient.core.server;

import java.net.IDN;
import java.util.Locale;

/** Where a server is, as the player or Maple wrote it. Two spellings of the same place are equal. */
public final class ServerAddress {
    public static final int DEFAULT_PORT = 25565;
    public final String host;
    public final int port;

    private ServerAddress(String host, int port) {
        this.host = host;
        this.port = port;
    }

    /** Null when the text can't be an address. */
    public static ServerAddress parse(String text) {
        if (text == null) return null;
        String host = text.trim();
        int port = DEFAULT_PORT;
        int bracket = host.startsWith("[") ? host.indexOf(']') : -1;
        int colon = host.lastIndexOf(':');
        if (bracket > 0 || colon >= 0 && host.indexOf(':') == colon) {
            if (colon > bracket) {
                try {
                    port = Integer.parseInt(host.substring(colon + 1));
                } catch (NumberFormatException bad) {
                    return null;
                }
                host = host.substring(0, colon);
            }
            if (bracket > 0) host = host.substring(1, bracket);
        }
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        try {
            if (host.indexOf(':') < 0) host = IDN.toASCII(host);
        } catch (IllegalArgumentException bad) {
            return null;
        }
        if (host.isEmpty() || host.length() > 253 || port < 1 || port > 65535) return null;
        for (int i = 0; i < host.length(); i++) if (host.charAt(i) <= ' ' || host.charAt(i) == '/') return null;
        return new ServerAddress(host.toLowerCase(Locale.ROOT), port);
    }

    @Override public boolean equals(Object other) {
        return other instanceof ServerAddress && ((ServerAddress) other).port == port && ((ServerAddress) other).host.equals(host);
    }

    @Override public int hashCode() { return host.hashCode() * 31 + port; }

    @Override public String toString() { return host + ":" + port; }
}
