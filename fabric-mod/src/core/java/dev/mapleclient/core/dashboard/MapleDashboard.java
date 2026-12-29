package dev.mapleclient.core.dashboard;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.runtime.Background;
import dev.mapleclient.core.runtime.Download;
import dev.mapleclient.core.runtime.RuntimeEnvironment;

/**
 * The dashboard for the menus of every version. {@link #get()} always has something to show and never waits. The website is asked once
 * per start of the game. The setting {@code dashboard.url} or {@code -Dmaple.dashboard.url=https://...} names another address; an empty
 * property switches the download off.
 */
public final class MapleDashboard {
    private static final String WEBSITE = "https://mapleclient.net/api/v1/client/dashboard";
    private static DashboardRepository repository;
    private static boolean asked;

    private MapleDashboard() { }

    private static synchronized DashboardRepository repository() {
        if (repository == null) repository = new DashboardRepository(RuntimeEnvironment.gameDirectory(), Download.HTTPS);
        return repository;
    }

    /** The same object until the website has sent something new. */
    public static DashboardConfig get() { return repository().get(); }

    /** For the title screen, whenever it opens. */
    public static synchronized void refreshOnce() {
        if (asked) return;
        asked = true;
        String set = MapleConfig.get(RuntimeEnvironment.gameDirectory()).getString("dashboard.url", "").trim();
        final String url = System.getProperty("maple.dashboard.url", System.getProperty("cirrus.dashboard.url", set.isEmpty() ? WEBSITE : set)).trim();
        if (url.isEmpty()) return;
        final DashboardRepository to = repository();
        Background.THREADS.execute(new Runnable() {
            @Override public void run() { to.refresh(url); }
        });
    }

    /** Only for game tests: reads the saved document again and asks nobody. */
    public static synchronized void reloadForTest() {
        repository = null;
        asked = true;
    }
}
