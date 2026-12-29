package dev.mapleclient.client.ui;

import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Clean square module icon badge used inside {@link ModPane} headers: matte surface with crisp tinted vector glyph.
 */
public final class ModTile {
    private ModTile() { }

    public static void draw(GuiGraphics g, MapleMod mod, boolean on, int x, int y, int size) {
        boolean planned = !mod.available();
        MapleTheme t = Look.CURRENT;
        int accentInk = t.light ? t.accent : t.accentLight;
        float r = Math.max(5f, size / 3.8f);
        int bg = on ? Gfx.withAlpha(t.accent, t.light ? 0x22 : 0x30) : (planned ? t.subtleSurface : t.cardSurface);
        int border = on ? Gfx.withAlpha(t.accent, 0x80) : t.border;
        Gfx.fillRound(g, x, y, size, size, r, bg);
        Gfx.strokeRound(g, x, y, size, size, r, 0.5f, border);
        int glyph = Math.round(size * 0.75f / 2f) * 2;
        int ink = (planned ? Gfx.scaleAlpha(t.muted, 0.7f) : t.text);
        Glyphs.mod(g, mod.icon(), x + (size - glyph) / 2, y + (size - glyph) / 2, glyph, ink, planned ? ink : accentInk);
    }
}
