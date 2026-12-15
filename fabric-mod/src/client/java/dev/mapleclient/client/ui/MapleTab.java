package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Unified Feather-inspired selectable tab / chip with crisp ember underline & optional alert dot. */
public final class MapleTab {
    private MapleTab() { }

    public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h, String label, boolean selected, boolean hovered, boolean alertDot, MapleTheme t) {
        int accentInk = t.light ? t.accent : t.accentLight;
        int fill = selected ? t.cardSelected : (hovered ? t.cardHover : t.cardFill);
        int border = selected ? Gfx.withAlpha(t.accent, 0x88) : (hovered ? t.elevatedBorder : t.border);
        Gfx.fillRound(g, x, y, w, h, 5, fill);
        Gfx.strokeRound(g, x, y, w, h, 5, 0.5f, border);
        if (selected && w > 14) {
            Gfx.fillRound(g, x + 6, y + h - 2.5f, w - 12, 2f, 1f, accentInk);
        }
        int fg = selected ? t.text : (hovered ? t.text : t.muted);
        MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, label, w - (alertDot ? 14 : 8)), x + w / 2 - (alertDot ? 2 : 0), y + (h - 7) / 2, fg);
        if (alertDot) {
            MapleNotificationIndicator.drawDot(g, x + w - 7, y + 3, 4, t);
        }
    }
}
