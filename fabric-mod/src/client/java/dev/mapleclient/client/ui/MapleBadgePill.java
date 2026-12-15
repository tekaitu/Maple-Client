package dev.mapleclient.client.ui;

import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Restrained Maple badge, role tag, and unread counter chips.
 * Used sparingly so identity tags (at most 1 separate pill after IGN) and unread counters stay crisp.
 */
public final class MapleBadgePill {
    private MapleBadgePill() { }

    public static int drawTag(GuiGraphics g, Font font, String label, int accentColor, int x, int y, int h, int maxW) {
        if (label == null || label.isEmpty() || maxW < 18) return 0;
        String fitted = MapleUi.fitSmall(font, label, maxW - 8);
        int w = Math.min(maxW, MapleUi.smallWidth(font, fitted) + 10);
        Gfx.fillRound(g, x, y, w, h, 3.5f, Gfx.withAlpha(accentColor, 0x2E));
        Gfx.strokeRound(g, x, y, w, h, 3.5f, 0.5f, Gfx.withAlpha(accentColor, 0x8A));
        MapleUi.centeredSmall(g, font, fitted, x + w / 2, y + (h - 7) / 2, accentColor);
        return w;
    }

    public static void drawSolid(GuiGraphics g, Font font, String label, int bgColor, int x, int y, int h) {
        if (label == null || label.isEmpty()) return;
        int w = MapleUi.smallWidth(font, label) + 12;
        Gfx.fillRound(g, x, y, w, h, 4.5f, bgColor);
        MapleUi.centeredSmall(g, font, label, x + w / 2, y + (h - 7) / 2, Colors.onColor(bgColor));
    }

    public static void drawUnreadCount(GuiGraphics g, Font font, int count, int centerX, int y, MapleTheme t) {
        if (count <= 0) return;
        String text = count > 99 ? "99+" : (count > 9 ? "9+" : String.valueOf(count));
        int w = Math.max(15, MapleUi.smallWidth(font, text) + 7);
        int bg = 0xFFEF4444;
        Gfx.fillRound(g, centerX - w / 2f, y, w, 13, 6.5f, bg);
        MapleUi.centeredSmall(g, font, text, centerX, y + 3, 0xFFFFFFFF);
    }
}
