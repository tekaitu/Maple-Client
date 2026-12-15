package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** Unified square icon button styling (top-right cluster, bell, close, back, quick actions). */
public final class MapleIconButton {
    private MapleIconButton() { }

    public static MapleButton widget(int x, int y, int size, int glyph, String tooltip, Button.OnPress action) {
        MapleButton btn = MapleButton.icon(x, y, size, glyph, action);
        if (tooltip != null && !tooltip.isEmpty()) {
            btn.setTooltip(Tooltip.create(Component.literal(tooltip)));
        }
        return btn;
    }

    public static void draw(GuiGraphics g, int x, int y, int size, int glyph, boolean hovered, boolean selected, boolean alertDot, MapleTheme t) {
        float r = Math.min(size * 0.24f, 7f);
        int fill = selected ? t.cardSelected : (hovered ? t.cardHover : t.cardFill);
        int border = selected ? t.accent : (hovered ? (t.light ? t.accent : t.accentLight) : t.border);
        Gfx.fillRound(g, x, y, size, size, r, fill);
        if (t.glass) MapleUi.glassSheen(g, x, y, size, size, r, 0x10);
        Gfx.strokeRound(g, x, y, size, size, r, 0.5f, border);
        int iconSize = Math.max(9, Math.round(size * 0.58f));
        int ink = selected ? (t.light ? t.accent : t.accentLight) : (hovered ? t.text : t.muted);
        Glyphs.draw(g, glyph, x + (size - iconSize) / 2, y + (size - iconSize) / 2, iconSize, ink);
        if (alertDot) {
            MapleNotificationIndicator.drawDot(g, x + size - 7, y + 2, 5, t);
        }
    }
}
