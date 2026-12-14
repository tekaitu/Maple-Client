package dev.mapleclient.client.ui;

import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The square module icon: a tile in the theme's accent with a soft outer glow and highlight rim when active,
 * a quiet neutral tile with a hairline rim when off, and a dim tile for a planned module.
 */
public final class ModTile {
    private ModTile() { }

    public static void draw(GuiGraphics g, MapleMod mod, boolean on, int x, int y, int size) {
        boolean planned = !mod.available();
        MapleTheme t = Look.CURRENT;
        int accent = t.accent;
        float r = Math.max(5f, size / 3.8f);
        if (on) {
            Gfx.fillRound(g, x - 1, y - 1, size + 2, size + 2, r + 1, t.accentGlow);
        }
        Gfx.fillRound(g, x, y, size, size, r, on ? accent : (planned ? Look.SURFACE : Look.SURFACE_HOVER));
        Gfx.strokeRound(g, x, y, size, size, r, 0.5f, on ? Gfx.withAlpha(t.onAccent, 0x45) : Look.BORDER);
        int glyph = Math.round(size * 0.58f / 2f) * 2;
        int ink = on ? Colors.onColor(accent) : (planned ? Gfx.scaleAlpha(t.muted, 0.7f) : t.text);
        Glyphs.draw(g, mod.icon(), x + (size - glyph) / 2, y + (size - glyph) / 2, glyph, ink);
    }
}
