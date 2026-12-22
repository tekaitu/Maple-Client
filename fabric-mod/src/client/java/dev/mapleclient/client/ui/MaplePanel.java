package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Unified Maple surface container system: floating windows, elevated panels, and hairline dividers
 * with restrained matte graphite tones and clean border geometry.
 */
public final class MaplePanel {
    private MaplePanel() { }

    public static void floating(GuiGraphics g, int x, int y, int w, int h, int radius, MapleTheme t) {
        MapleUi.panel(g, x, y, w, h, radius, t);
    }

    public static void rail(GuiGraphics g, int x, int y, int w, int h, int radius, MapleTheme t) {
        if (w <= 0 || h <= 0) return;
        Gfx.fillRound(g, x - 1, y - 1, w + 2, h + 3, radius + 1, t.light ? 0x18000000 : 0x26000000);
        Gfx.fillRound(g, x, y, w, h, radius, t.railBg);
        if (t.glass) MapleUi.glassSheen(g, x, y, w, h, radius, 0x14);
        Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, t.elevatedBorder);
    }

    public static void translucentCard(GuiGraphics g, int x, int y, int w, int h, int radius, MapleTheme t) {
        if (w <= 0 || h <= 0) return;
        int fill = t.glass
            ? (t.light ? Gfx.withAlpha(t.panel, 0xE8) : Gfx.withAlpha(t.panel | 0xFF000000, 0xC8))
            : (t.panel | 0xFF000000);
        Gfx.fillRound(g, x - 1, y - 1, w + 2, h + 3, radius + 1, t.light ? 0x16000000 : 0x28000000);
        Gfx.fillRound(g, x, y, w, h, radius, fill);
        if (t.glass) MapleUi.glassSheen(g, x, y, w, h, radius, 0x12);
        Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, t.elevatedBorder);
    }

    public static void popup(GuiGraphics g, int x, int y, int w, int h, int radius, MapleTheme t) {
        MapleUi.popup(g, x, y, w, h, radius, t);
    }

    public static void card(GuiGraphics g, int x, int y, int w, int h, float radius, int fill, int border, int accentBar) {
        MapleUi.elevatedCard(g, x, y, w, h, radius, fill, border, accentBar);
    }

    public static void divider(GuiGraphics g, int x, int y, int w, MapleTheme t) {
        if (w <= 0) return;
        McCanvas.of(g).fill(x, y, x + w, y + 1, t.divider);
    }

    public static void verticalDivider(GuiGraphics g, int x, int y, int h, MapleTheme t) {
        if (h <= 0) return;
        McCanvas.of(g).fill(x, y, x + 1, y + h, t.divider);
    }
}
