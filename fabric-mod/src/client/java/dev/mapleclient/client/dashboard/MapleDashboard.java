package dev.mapleclient.client.dashboard;

import dev.mapleclient.core.config.MapleConfig;
import net.minecraft.client.Minecraft;

/**
 * Entry point for screens: {@code MapleDashboard.get()} always returns usable data (cache, else bundled fallback).
 * A background refresh runs once per session, and only when a dashboard URL is configured via the
 * {@code dashboard.url} setting or the {@code -Dmaple.dashboard.url=https://...} JVM property.
 */
public final class MapleDashboard {
    private static DashboardRepository repository;
    private static boolean refreshStarted;
    private MapleDashboard() { }

    private static synchronized DashboardRepository repository() {
        if (repository == null) repository = new DashboardRepository(Minecraft.getInstance().gameDirectory.toPath());
        return repository;
    }

    public static DashboardConfig get() { return repository().get(); }

    /** CI only: forget loaded state so a freshly written cache file is read (used by the screenshot test with a labelled fixture). */
    public static synchronized void reloadForTest() { repository = null; refreshStarted = true; }

    /** Idempotent; safe to call from the title screen every time it opens. */
    public static synchronized void refreshOnce() {
        if (refreshStarted) return;
        refreshStarted = true;
        String configUrl = MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath()).getString("dashboard.url", "");
        String url = System.getProperty("maple.dashboard.url", System.getProperty("cirrus.dashboard.url", configUrl));
        if (!url.isBlank()) repository().refresh(url);
    }
}
