package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Unified Maple slider track, ember progress bar, knob, and value chip. */
public final class MapleSlider {
    private MapleSlider() { }

    public static void draw(GuiGraphics g, Font font, int tx, int cy, int tw, double fraction, String valueLabel,
                            int rightX, boolean active, boolean hoveringTrack, boolean hoveringValue, int textColor, MapleTheme t) {
        MapleComponentKit.slider(g, tx, cy, tw, fraction, active, hoveringTrack, t);
        if (valueLabel != null) {
            int vw = MapleUi.smallWidth(font, valueLabel);
            Gfx.fillRound(g, rightX - vw - 9, cy - 6, vw + 7, 12, 4, hoveringValue ? t.surfaceHover : Look.FIELD);
            if (hoveringValue) Gfx.strokeRound(g, rightX - vw - 9, cy - 6, vw + 7, 12, 4, 0.5f, t.light ? t.accent : t.accentLight);
            MapleUi.smallText(g, font, valueLabel, rightX - vw - 5, cy - 4, textColor, false);
        }
    }
}
