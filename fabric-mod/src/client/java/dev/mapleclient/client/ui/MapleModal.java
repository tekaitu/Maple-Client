package dev.mapleclient.client.ui;

import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Floating centered Maple modal container with dim scrim, elevated header, divider, and framed body. */
public final class MapleModal {
    private MapleModal() { }

    public static MenuLayout.Rect centeredBounds(int screenW, int screenH, int desiredW, int desiredH) {
        int w = Math.min(desiredW, Math.max(180, screenW - 24));
        int h = Math.min(desiredH, Math.max(120, screenH - 24));
        return new MenuLayout.Rect((screenW - w) / 2, (screenH - h) / 2, w, h);
    }

    public static void drawFrame(GuiGraphics g, Font font, MenuLayout.Rect bounds, String title, int iconGlyph, MapleTheme t) {
        if (bounds == null) return;
        Gfx.fillRound(g, bounds.x(), bounds.y(), bounds.w(), bounds.h(), 12, t.panel);
        MaplePanel.floating(g, bounds.x(), bounds.y(), bounds.w(), bounds.h(), 12, t);
        int hdrH = 30;
        Gfx.fillRound(g, bounds.x() + 1, bounds.y() + 1, bounds.w() - 2, hdrH, 11, t.headerFill);
        MaplePanel.divider(g, bounds.x() + 1, bounds.y() + hdrH + 1, bounds.w() - 2, t);
        int accentInk = t.light ? t.accent : t.accentLight;
        int tx = bounds.x() + 12;
        if (iconGlyph >= 0) {
            Glyphs.draw(g, iconGlyph, tx, bounds.y() + 9, 13, accentInk);
            tx += 20;
        }
        MapleUi.headingText(g, font, MapleUi.fit(font, title, bounds.right() - tx - 16, MapleUi::heading), tx, bounds.y() + 10, t.text);
    }
}
