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
        if (alertDot) {
            MapleNotificationIndicator.drawDot(g, x + w - 7, y + 3, 4, t);
        }
    }
}
