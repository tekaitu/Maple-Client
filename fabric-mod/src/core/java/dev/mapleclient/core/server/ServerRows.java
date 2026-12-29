package dev.mapleclient.core.server;

import dev.mapleclient.core.config.DataDir;
import dev.mapleclient.core.runtime.Background;
import dev.mapleclient.core.runtime.Download;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * What Maple adds to a row of Minecraft's own server list: a star for partners, a banner behind the text where the Maple team chose one, and the flag of the country.
 * Everything else about the list is Minecraft's. No method waits for the network or the disk. Render thread only.
 */
public final class ServerRows {
    /** In GUI units. The flag is as high as a line of text, and the name moves to the right by {@link #NAME_SHIFT} to make room for it. */
    public static final int FLAG_HEIGHT = 8, NAME_SHIFT = 14, STAR_SIZE = 8, STAR_GAP = 3;
    public static final int STAR_COLOR = 0xFFFFC83D;
    public static final String STAR_HINT = "Maple partner";
    /** The second line under the name of a country. */
    public static final String COUNTRY_HINT = "Country of the address, which can be a proxy.";

    /** One server. Ask {@link ServerRows#row} for it in every frame. */
    public final class Row {
        private final ServerAddress address;

        private Row(ServerAddress address) { this.address = address; }

        public boolean partner() { return address != null && website.listed().partner(address); }

        /** Null while it isn't known, and when there is none. */
        public Country country() { return address == null ? null : countries.of(address); }

        /** The banner for a row of this many screen pixels, or null. */
        public ServerBanner banner(int width, int height) {
            String url = address == null ? null : website.listed().banner(address);
            return url == null ? null : banners.of(url, width, height);
        }
    }

    /** Tests put their own here. */
    static ServerRows shared;
    final PartnerServers website;
    private final ServerCountries countries;
    private final ServerBanners banners;
    private final Map<String, Row> rows = new HashMap<String, Row>();

    ServerRows(Path cache, Download download, ServerCountries.Resolver resolver, Executor threads, ServerCountries.Clock clock) {
        website = new PartnerServers(download, threads, clock);
        countries = new ServerCountries(cache.resolve("server-countries.txt"), resolver, threads, clock);
        banners = new ServerBanners(cache.resolve("server-banners"), download, threads, clock);
    }

    public static ServerRows get(Path gameFolder) {
        if (shared == null) shared = new ServerRows(DataDir.configDir(gameFolder).resolve("cache"), Download.HTTPS, new GameResolver(), Background.THREADS, new ServerCountries.Clock() {
            @Override public long millis() { return System.currentTimeMillis(); }
        });
        return shared;
    }

    public Row row(String address) {
        Row row = rows.get(address);
        if (row == null) {
            if (rows.size() > 1000) rows.clear();
            rows.put(address, row = new Row(ServerAddress.parse(address)));
        }
        return row;
    }
}
