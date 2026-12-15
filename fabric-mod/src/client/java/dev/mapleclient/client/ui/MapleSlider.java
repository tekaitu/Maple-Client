package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Unified Maple slider track, ember progress bar, knob, and value chip. */
public final class MapleSlider {
    private MapleSlider() { }

    public static void draw(GuiGraphics g, Font font, int tx, int cy, int tw, double fraction, String valueLabel,
                            int rightX, boolean active, boolean hoveringTrack, boolean hoveringValue, int textColor, MapleTheme t) {
        Gfx.fillRound(g, tx, cy - 2, tw, 4, 2, active ? Gfx.scaleAlpha(t.border, 0.9f) : Gfx.scaleAlpha(t.border, 0.4f));
        Gfx.fillRound(g, tx, cy - 2, Math.max(3, (float) (tw * fraction)), 4, 2, active ? t.accent : Gfx.scaleAlpha(t.accent, 0.4f));
        float kr = hoveringTrack ? 5.5f : 4.5f;
        float kcx = tx + (float) (tw * fraction);
        if (active) Gfx.fillRound(g, kcx - kr - 1, cy - kr - 1, 2 * kr + 2, 2 * kr + 2, kr + 1, Gfx.withAlpha(t.accent, hoveringTrack ? 120 : 70));
        Gfx.fillRound(g, kcx - kr, cy - kr, 2 * kr, 2 * kr, kr, active ? 0xFFFFFFFF : Gfx.scaleAlpha(0xFFFFFFFF, 0.4f));
        if (t.light && active) Gfx.strokeRound(g, kcx - kr, cy - kr, 2 * kr, 2 * kr, kr, 0.6f, t.accent);
        if (valueLabel != null) {
            int vw = MapleUi.smallWidth(font, valueLabel);
            Gfx.fillRound(g, rightX - vw - 9, cy - 6, vw + 7, 12, 4, hoveringValue ? t.surfaceHover : Look.FIELD);
            if (hoveringValue) Gfx.strokeRound(g, rightX - vw - 9, cy - 6, vw + 7, 12, 4, 0.5f, t.light ? t.accent : t.accentLight);
            MapleUi.smallText(g, font, valueLabel, rightX - vw - 5, cy - 4, textColor, false);
        }
    }
}
