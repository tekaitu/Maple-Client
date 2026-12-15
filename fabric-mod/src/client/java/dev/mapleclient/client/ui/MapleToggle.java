package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;

/** Unified Maple toggle switch wrapper delegating to shared theme tokens. */
public final class MapleToggle {
    private MapleToggle() { }

    public static void draw(GuiGraphics g, int x, int y, boolean on, float progress, MapleTheme t) {
        draw(g, x, y, on, progress, true, t);
    }

    public static void draw(GuiGraphics g, int x, int y, boolean on, float progress, boolean active, MapleTheme t) {
        MapleUi.toggle(g, x, y, on, progress, t);
        if (!active) {
            Gfx.fillRound(g, x, y, 24, 12, 6, Gfx.withAlpha(t.panel | 0xFF000000, 150));
        }
    }
}
