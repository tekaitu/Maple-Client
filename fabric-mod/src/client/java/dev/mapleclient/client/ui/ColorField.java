package dev.mapleclient.client.ui;

import dev.mapleclient.core.hud.HudColors;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** A colour option's control in a settings list: a pill with the current colour and its hex code. Clicking it opens the colour picker. */
public final class ColorField {
    private ColorField() { }

    public static void draw(GuiGraphics g, Font font, String hex, int x, int cy, int w, boolean hover, MapleTheme t, boolean active) {
        Gfx.fillRound(g, x, cy - 9, w, 18, 5, active ? (hover ? Look.SURFACE_HOVER : t.surface) : Gfx.scaleAlpha(t.surface, 0.5f));
        Gfx.strokeRound(g, x, cy - 9, w, 18, 5, 0.5f, hover && active ? t.accentLight : t.border);
        int argb = HudColors.argb(hex);
        Gfx.fillRound(g, x + 4, cy - 5, 14, 10, 3, active ? argb : Gfx.scaleAlpha(argb, 0.4f));
        Gfx.strokeRound(g, x + 4, cy - 5, 14, 10, 3, 0.5f, Gfx.withAlpha(t.light ? 0xFF2D2822 : 0xFFFFFFFF, active ? 90 : 40));
        MapleUi.smallText(g, font, hex, x + 24, cy - 4, active ? t.text : Gfx.scaleAlpha(t.muted, 0.6f), false);
    }
}
