package dev.mapleclient.client.ui;

import dev.mapleclient.client.MapleMenuScreen;
import dev.mapleclient.client.PlatformOpen;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;

/**
 * Bottom-right Feather spotlight/content card on {@code MapleTitleScreen}.
 * Displays live {@link DashboardConfig} banners/featured/news/updates when available,
 * and falls back cleanly to the bundled local Maple Client card when offline or unconfigured.
 */
public final class MapleContentCard {
    private record CardItem(String tag, String title, String subtitle, String cta, String url, boolean openModsFallback) { }

    private MapleContentCard() { }

    public static void draw(GuiGraphics g, Font font, MenuLayout.Rect r, DashboardConfig dashboard, int mx, int my, MapleTheme t) {
        if (r == null) return;
        List<CardItem> items = collect(dashboard);
        int index = items.size() <= 1 ? 0 : (int) ((System.currentTimeMillis() / 9000L) % items.size());
        CardItem item = items.get(index);
        boolean hovered = r.contains(mx, my);

        float radius = Math.min(9f, r.h() * 0.12f);
        MaplePanel.translucentCard(g, r.x(), r.y(), r.w(), r.h(), Math.round(radius), t);
        if (item.openModsFallback() && r.w() >= 110 && r.h() >= 60) {
            MapleAssetTextures.drawFeaturedCard(g, r.x() + 1, r.y() + 1, r.w() - 2, r.h() - 2);
            Gfx.fillRound(g, r.x() + 1, r.y() + 1, r.w() - 2, r.h() - 2, radius - 1,
                t.light ? Gfx.withAlpha(t.panel, 0xCC) : Gfx.withAlpha(0xFF0E1015, hovered ? 0x86 : 0xA2));
        }
        if (hovered) {
            Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), radius, 0.6f, t.light ? t.accent : t.accentLight);
        }

        int pad = Math.max(7, Math.round(r.w() * 0.06f));
        int tw = r.w() - pad * 2;
        int y = r.y() + pad;
        int accentInk = t.light ? t.accent : t.accentLight;

        if (!item.tag().isEmpty()) {
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, item.tag().toUpperCase(java.util.Locale.ROOT), tw), r.x() + pad, y, accentInk, false);
            y += 10;
        }
        MapleUi.headingText(g, font, MapleUi.fit(font, item.title(), tw, MapleUi::heading), r.x() + pad, y, t.text);
        y += MapleUi.LINE + 3;

        int ctaReserve = item.cta().isEmpty() ? 0 : 16;
        for (String line : MapleUi.wrapSmall(font, item.subtitle(), tw, 3)) {
            if (y + 9 > r.bottom() - pad - ctaReserve) break;
            MapleUi.smallText(g, font, line, r.x() + pad, y, t.muted, false);
            y += 10;
        }

        if (!item.cta().isEmpty()) {
            int cw = Math.min(tw - (items.size() > 1 ? 24 : 0), MapleUi.smallWidth(font, item.cta()) + 14);
            int ch = 13;
            int cy = r.bottom() - pad - ch + 2;
            Gfx.fillRound(g, r.x() + pad, cy, cw, ch, 4.5f, hovered ? t.accentLight : t.accent);
            MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, item.cta(), cw - 8), r.x() + pad + cw / 2, cy + 3, t.onAccent);
        }

        if (items.size() > 1) {
            int dotActive = t.light ? t.accent : 0xFFFFFFFF;
            int dotIdle = t.light ? Gfx.withAlpha(t.muted, 0x66) : 0x66FFFFFF;
            for (int i = 0; i < items.size(); i++) {
                Gfx.fillRound(g, r.right() - pad - (items.size() - i) * 6, r.bottom() - 8, 3, 3, 1.5f, i == index ? dotActive : dotIdle);
            }
        }
    }

    public static boolean handleClick(Screen host, MenuLayout.Rect r, DashboardConfig dashboard, double mx, double my) {
        if (r == null || !r.contains(mx, my)) return false;
        List<CardItem> items = collect(dashboard);
        int index = items.size() <= 1 ? 0 : (int) ((System.currentTimeMillis() / 9000L) % items.size());
        CardItem item = items.get(index);
        if (item.openModsFallback()) {
            Minecraft.getInstance().setScreen(new MapleMenuScreen(host));
            return true;
        }
        return !item.url().isEmpty() && PlatformOpen.link(host, item.url());
    }

    private static List<CardItem> collect(DashboardConfig dashboard) {
        List<CardItem> out = new ArrayList<>();
        if (dashboard != null) {
            for (DashboardConfig.Banner b : dashboard.banners()) {
                out.add(new CardItem("Featured", b.title(), b.subtitle(), b.cta(), b.url(), false));
            }
            for (DashboardConfig.Featured f : dashboard.featured()) {
                out.add(new CardItem("Spotlight", f.title(), f.subtitle(), "Open", f.url(), false));
            }
            for (DashboardConfig.Update u : dashboard.updates()) {
                out.add(new CardItem("Update " + u.version(), u.title(), u.body(), "Notes", u.url(), false));
            }
            for (DashboardConfig.News n : dashboard.news()) {
                out.add(new CardItem("News", n.title(), n.body(), "Read", n.url(), false));
            }
        }
        if (out.isEmpty()) {
            out.add(new CardItem("Maple 1.21.11", "Maple Client", "HUD widgets, cosmetics & social tools", "Open Mods", "", true));
        }
        return out;
    }
}
