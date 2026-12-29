package dev.mapleclient.core.server;

import dev.mapleclient.core.cosmetics.MiniJson;
import dev.mapleclient.core.runtime.Download;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Maple's partner servers, and the servers that the Maple team gives a banner, which need not be partners. Both come from Maple's own website and from nowhere else: no setting changes the address, and
 * nothing is read from a file, because a player could edit both. Until the website has answered, no server is a partner.
 */
final class PartnerServers {
    static final String URL = "https://mapleclient.net/api/v1/client/servers/partners";
    static final long KEEP = 60 * 60 * 1000L, TRY_AGAIN = 10 * 60 * 1000L;
    private static final int MAX_BYTES = 1024 * 1024, MAX_SERVERS = 500;

    /** What the website said. */
    static final class Listed {
        static final Listed NOTHING = new Listed();
        private final Set<ServerAddress> partners = new HashSet<ServerAddress>();
        private final Map<ServerAddress, String> banners = new HashMap<ServerAddress, String>();

        boolean partner(ServerAddress address) { return partners.contains(address); }

        /** An https address, or null. */
        String banner(ServerAddress address) { return banners.get(address); }
    }

    private final Download download;
    private final Executor threads;
    private final ServerCountries.Clock clock;
    private volatile Listed listed = Listed.NOTHING;
    private volatile long until;
    private volatile boolean asking;

    PartnerServers(Download download, Executor threads, ServerCountries.Clock clock) {
        this.download = download;
        this.threads = threads;
        this.clock = clock;
    }

    /** The last answer. Asks the website again when it is old. */
    Listed listed() {
        if (!asking && clock.millis() >= until) {
            asking = true;
            threads.execute(new Runnable() {
                @Override public void run() { ask(); }
            });
        }
        return listed;
    }

    private void ask() {
        try {
            listed = parse(new String(download.get(URL, MAX_BYTES), StandardCharsets.UTF_8));
            until = clock.millis() + KEEP;
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            until = clock.millis() + TRY_AGAIN;
        } finally {
            asking = false;
        }
    }

    /**
     * {@code {"servers": [{"address": "...", "bannerUrl": "..."}], "banners": [{"address": "...", "bannerUrl": "..."}]}}. Only "servers" are
     * partners; "banners" may be missing and wins where both name a server. An entry that makes no sense is left out.
     */
    static Listed parse(String json) {
        Object root = MiniJson.parse(json);
        Object servers = root instanceof Map ? ((Map<?, ?>) root).get("servers") : null;
        if (!(servers instanceof List)) throw new IllegalArgumentException("No list of servers");
        Listed found = new Listed();
        add(found, (List<?>) servers, true);
        Object banners = ((Map<?, ?>) root).get("banners");
        if (banners instanceof List) add(found, (List<?>) banners, false);
        return found;
    }

    private static void add(Listed found, List<?> entries, boolean partners) {
        for (Object entry : entries.subList(0, Math.min(entries.size(), MAX_SERVERS))) {
            if (!(entry instanceof Map)) continue;
            Object text = ((Map<?, ?>) entry).get("address");
            ServerAddress address = text instanceof String ? ServerAddress.parse((String) text) : null;
            if (address == null) continue;
            if (partners) found.partners.add(address);
            String banner = https(((Map<?, ?>) entry).get("bannerUrl"));
            if (banner != null) found.banners.put(address, banner);
        }
    }

    /** Null for anything else. */
    private static String https(Object url) {
        if (!(url instanceof String) || ((String) url).length() > 500) return null;
        try {
            URI uri = URI.create((String) url);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null ? uri.toString() : null;
        } catch (IllegalArgumentException bad) {
            return null;
        }
    }
}
