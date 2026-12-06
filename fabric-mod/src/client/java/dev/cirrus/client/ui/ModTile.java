package dev.cirrus.client.ui;

import dev.cirrus.core.module.CirrusMod;
import dev.cirrus.core.render.Colors;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The square module icon: a tile in the theme's accent with a one-colour glyph when the module is on, a quiet neutral tile with a soft
 * glyph when it is off, and a dim grey glyph for a planned module that is not built yet.
 */
public final class ModTile {
    private ModTile() { }

    public static void draw(GuiGraphics g, CirrusMod mod, boolean on, int x, int y, int size) {
        boolean planned = !mod.available();
        int accent = Look.CURRENT.accent;
        Gfx.fillRound(g, x, y, size, size, Math.max(4, size / 4f), on ? accent : (planned ? Look.SURFACE : Look.SURFACE_HOVER));
        int glyph = Math.round(size * 0.6f / 2f) * 2;
        int ink = on ? Colors.onColor(accent) : (planned ? 0xFF6E6E6E : 0xFFD8D8D8);
        Glyphs.draw(g, mod.icon(), x + (size - glyph) / 2, y + (size - glyph) / 2, glyph, ink);
    }
}
