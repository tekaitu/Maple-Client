package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.Buttons;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;

/** Unified square icon button styling (top-right cluster, bell, close, back, quick actions). */
public final class MapleIconButton {
    private MapleIconButton() { }

    public static MapleButton widget(int x, int y, int size, int glyph, String tooltip, Button.OnPress action) {
        MapleButton btn = MapleButton.icon(x, y, size, glyph, action);
        if (tooltip != null && !tooltip.isEmpty()) {
            btn.mapleTooltip(tooltip);
        }
        return btn;
    }

    public static void draw(GuiGraphics g, int x, int y, int size, int glyph, boolean hovered, boolean selected, boolean alertDot, MapleTheme t) {
        float r = Math.min(size * 0.20f, 6f);
        Buttons.Ink ink = MapleComponentKit.button(g, x, y, size, size, Math.min(r * 1.5f, size * 0.32f), Buttons.Variant.ICON,
            new MapleComponentKit.State(true, hovered, false, false, selected), hovered ? 1f : 0f, 0f, selected ? 1f : 0f, t);
        int iconSize = Math.min(MapleComponentKit.ICON_GLYPH, Math.max(9, Math.round(size * 0.54f)));
        Glyphs.draw(g, glyph, x + (size - iconSize) / 2, y + (size - iconSize) / 2, iconSize, ink.icon());
        if (alertDot) {
            MapleNotificationIndicator.drawDot(g, x + size - 7, y + 2, 5, t);
        }
    }
}
