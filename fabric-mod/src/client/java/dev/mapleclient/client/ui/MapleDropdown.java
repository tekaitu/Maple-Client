package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Shared dropdown pill button chrome used across ModSettings, Appearance, and Profile selectors. */
public final class MapleDropdown {
    private MapleDropdown() { }

    public static void drawTrigger(GuiGraphics g, Font font, int x, int cy, int w, String label, boolean open, boolean active, MapleTheme t) {
        drawTrigger(g, font, x, cy, w, label, open, false, active, t);
    }

    public static void drawTrigger(GuiGraphics g, Font font, int x, int cy, int w, String label, boolean open, boolean hovered, boolean active, MapleTheme t) {
        int accentInk = t.light ? t.accent : t.accentLight;
        int fill = active ? (hovered ? Look.FIELD_HOVER : Look.FIELD) : Gfx.scaleAlpha(t.surface, 0.5f);
        int border = open ? accentInk : (active && hovered ? Gfx.withAlpha(accentInk, 0x90) : t.border);
        Gfx.fillRound(g, x, cy - 9, w, 18, 5, fill);
        Gfx.strokeRound(g, x, cy - 9, w, 18, 5, 0.5f, border);
        String shown = MapleUi.fitBody(font, label, w - 24);
        MapleUi.text(g, font, shown, x + 7, cy - MapleUi.LINE / 2, active ? t.text : Gfx.scaleAlpha(t.muted, 0.6f), false);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x + w - 10, cy);
        pose.rotate((float) (open ? -Math.PI / 2 : Math.PI / 2));
        Glyphs.draw(g, dev.mapleclient.core.render.Icons.CHEVRON, -4, -4, 8, open ? accentInk : (active ? (hovered ? t.text : t.muted) : Gfx.scaleAlpha(t.muted, 0.5f)));
        pose.popMatrix();
    }
}
