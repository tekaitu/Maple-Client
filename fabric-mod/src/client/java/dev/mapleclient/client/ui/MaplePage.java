package dev.mapleclient.client.ui;

import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Shared page anatomy. Coordinates are Minecraft GUI units. */
public final class MaplePage {
    private MaplePage() { }

    public static void surface(GuiGraphics g, int x, int y, int w, int h, MapleTheme t) {
        if (w < 1 || h < 1) return;
        Gfx.fillRound(g, x, y, w, h, MapleDesignTokens.RADIUS_PANEL, t.panel);
        Gfx.strokeRound(g, x, y, w, h, MapleDesignTokens.RADIUS_PANEL, 0.5f, t.border);
    }

    public static void header(GuiGraphics g, Font font, int x, int y, int w,
                              String title, String description, MapleTheme t) {
        surface(g, x, y, w, 36, t);
        Gfx.fillRound(g, x + 8, y + 8, 3, 20, 1.5f, t.accent);
        MapleUi.headingText(g, font, title, x + 17, y + 6, t.text);
        if (description != null && !description.isEmpty())
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, description, w - 28), x + 17, y + 20, t.muted, false);
    }

    public static void section(GuiGraphics g, Font font, int x, int y, String label, MapleTheme t) {
        section(g, font, x, y, label, t.muted);
    }

    /** Section heading in an explicit colour, for headings drawn on the backdrop rather than on a surface. */
    public static void section(GuiGraphics g, Font font, int x, int y, String label, int color) {
        MapleUi.smallText(g, font, label.toUpperCase(java.util.Locale.ROOT), x, y, color, false);
    }

    public static void empty(GuiGraphics g, Font font, int x, int y, int w, int h,
                             int icon, String title, String detail, MapleTheme t) {
        int cx = x + w / 2, cy = y + Math.max(8, (h - 55) / 2);
        Gfx.fillRound(g, cx - 15, cy, 30, 30, MapleDesignTokens.RADIUS_CONTROL, t.subtleSurface);
        Glyphs.draw(g, icon, cx - 8, cy + 7, 16, t.light ? t.accent : t.accentLight);
        MapleUi.centered(g, font, title, cx, cy + 35, t.text);
        if (detail != null) MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, detail, Math.max(20, w - 16)), cx, cy + 48, t.muted);
    }
}
