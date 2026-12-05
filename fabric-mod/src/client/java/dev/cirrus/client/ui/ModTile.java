package dev.cirrus.client.ui;

import dev.cirrus.core.module.CirrusMod;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The square module icon. The icon is drawn in its own colours (see {@code IconColors}): when the module is on it sits on a deep tile
 * tinted with the icon's colour and a fine rim of the same colour, when it is off the tile is neutral and the icon is dimmed, and a
 * planned module that is not built yet shows a grey flat glyph. The Maple orange stays an accent for the active states elsewhere.
 */
public final class ModTile {
    private ModTile() { }

    public static void draw(GuiGraphics g, CirrusMod mod, boolean on, int x, int y, int size) {
        boolean planned = !mod.available();
        float r = Math.max(4, size / 4f);
        int base = dev.cirrus.core.render.IconColors.base(mod.icon());
        int fill = on ? Gfx.withAlpha(Gfx.mix(base, 0xFF101216, 0.66f), 0xF0) : (planned ? Look.SURFACE : Look.SURFACE_HOVER);
        Gfx.fillRound(g, x, y, size, size, r, fill);
        if (on) Gfx.strokeRound(g, x, y, size, size, r, 0.75f, Gfx.withAlpha(base, 0xB4));
        int glyph = Math.round(size * 0.64f / 2f) * 2;
        int gx = x + (size - glyph) / 2, gy = y + (size - glyph) / 2;
        if (planned) Glyphs.draw(g, mod.icon(), gx, gy, glyph, 0xFF6E6E6E);
        else Glyphs.drawColor(g, mod.icon(), gx, gy, glyph, on ? 255 : 150);
    }
}
