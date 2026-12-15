package dev.mapleclient.client.ui;

import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.layout.SocialLayout;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/** Unified themed tooltip card rendered cleanly above widgets and clamped inside the screen. */
public final class MapleTooltip {
    private MapleTooltip() { }

    public static void draw(GuiGraphics g, Font font, String text, int mx, int my, int screenW, int screenH, MapleTheme t) {
        if (text == null || text.isBlank()) return;
        int maxW = Math.min(220, Math.max(100, screenW - 16));
        List<String> lines = MapleUi.wrapSmall(font, text, maxW - 14, 4);
        if (lines.isEmpty()) return;
        int widest = 0;
        for (String line : lines) widest = Math.max(widest, MapleUi.smallWidth(font, line));
        int w = widest + 14;
        int h = lines.size() * 11 + 8;
        MenuLayout.Rect box = SocialLayout.clampedPopover(mx + 10, my + 12, w, h, screenW, screenH);
        MaplePanel.popup(g, box.x(), box.y(), box.w(), box.h(), 6, t);
        int ly = box.y() + 5;
        for (String line : lines) {
            MapleUi.smallText(g, font, line, box.x() + 7, ly, t.text, false);
            ly += 11;
        }
    }
}
