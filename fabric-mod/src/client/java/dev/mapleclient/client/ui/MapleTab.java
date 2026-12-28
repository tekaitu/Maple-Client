package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.theme.MapleDesignTokens;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Unified Maple selectable tab with crisp ember underline and optional alert dot. */
public final class MapleTab {
    private MapleTab() { }

    public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h, String label, boolean selected, boolean hovered, boolean alertDot, MapleTheme t) {
        MapleComponentKit.Ink ink = MapleComponentKit.button(g, x, y, w, h, MapleDesignTokens.RADIUS_CONTROL, MapleComponentKit.ButtonVariant.TAB,
            new MapleComponentKit.State(true, hovered, false, false, selected), hovered ? 1f : 0f, 0f, selected ? 1f : 0f, t);
        MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, label, w - (alertDot ? 14 : 8)), x + w / 2 - (alertDot ? 2 : 0), y + (h - 7) / 2, ink.text());
        alert(g, x, y, w, alertDot, t);
    }

    /** A square tab with an icon, for places where the words don't fit. */
    public static void drawIcon(GuiGraphics g, int x, int y, int w, int h, int icon, boolean selected, boolean hovered, boolean alertDot, MapleTheme t) {
        MapleComponentKit.Ink ink = MapleComponentKit.button(g, x, y, w, h, MapleDesignTokens.RADIUS_CONTROL, MapleComponentKit.ButtonVariant.TAB,
            new MapleComponentKit.State(true, hovered, false, false, selected), hovered ? 1f : 0f, 0f, selected ? 1f : 0f, t);
        Glyphs.draw(g, icon, x + (w - 10) / 2, y + (h - 10) / 2, 10, ink.icon());
        alert(g, x, y, w, alertDot, t);
    }

    private static void alert(GuiGraphics g, int x, int y, int w, boolean alertDot, MapleTheme t) {
        if (alertDot) {
            MapleNotificationIndicator.drawDot(g, x + w - 7, y + 3, 4, t);
        }
    }
}
