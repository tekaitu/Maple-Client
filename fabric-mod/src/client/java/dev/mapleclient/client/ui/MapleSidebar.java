package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Shared Feather-style sidebar list item with icon, active ember indicator strip, count badge, and hover state. */
public final class MapleSidebar {
    private MapleSidebar() { }

    public static void drawItem(GuiGraphics g, Font font, int x, int y, int w, int h, String label, int glyph, int count,
                                boolean selected, boolean hovered, MapleTheme t) {
        int accentInk = t.light ? t.accent : t.accentLight;
        int fill = selected ? t.cardSelected : (hovered ? t.cardHover : 0x00000000);
        if ((fill >>> 24) != 0) {
            Gfx.fillRound(g, x, y, w, h, 6, fill);
        }
        if (selected) {
            Gfx.strokeRound(g, x, y, w, h, 6, 0.5f, Gfx.withAlpha(t.accent, 0x80));
            Gfx.fillRound(g, x + 2, y + 4, 2, h - 8, 1, accentInk);
        }
        int fg = selected ? t.text : (hovered ? t.text : t.muted);
        int iconColor = selected ? accentInk : fg;
        int ix = x + 8;
        int iy = y + (h - 11) / 2;
        if (glyph >= 0) {
            Glyphs.draw(g, glyph, ix, iy, 11, iconColor);
            ix += 17;
        }
        String countText = count >= 0 ? String.valueOf(count) : "";
        int countReserve = count >= 0 ? MapleUi.smallWidth(font, countText) + 12 : 6;
        String fitted = MapleUi.fitBody(font, label, Math.max(24, x + w - ix - countReserve));
        MapleUi.text(g, font, fitted, ix, y + (h - MapleUi.LINE) / 2, fg, false);
        if (count >= 0) {
            MapleUi.rightSmall(g, font, countText, x + w - 7, y + (h - MapleUi.LINE) / 2 + 1, selected ? accentInk : t.muted);
        }
    }
}
