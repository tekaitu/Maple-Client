package dev.cirrus.client.ui;

import dev.cirrus.core.hud.HudColors;
import dev.cirrus.core.settings.Setting;
import dev.cirrus.core.theme.CirrusTheme;
import net.minecraft.client.gui.GuiGraphics;

/** Colour options drawn as a row of clickable colour swatches instead of a name to cycle through. Shared by the Click GUI and the module settings. */
public final class Swatches {
    private static final int SIZE = 11, GAP = 3;

    private Swatches() { }

    /** True when {@code s} is a colour option (its choices have colours attached). */
    public static boolean is(Setting s) { return !s.choices().isEmpty() && HudColors.swatch(s, s.choices().get(0)) != 0; }

    /** Width of the whole row. */
    public static int width(Setting s) { return s.choices().size() * (SIZE + GAP) - GAP; }

    private static int left(Setting s, int right) { return right - width(s); }

    /** Draws the row right-aligned to {@code right}, vertically centred on {@code cy}. */
    public static void draw(GuiGraphics g, Setting s, String value, int right, int cy, int mx, int my, CirrusTheme t, boolean active) {
        int x = left(s, right);
        for (String c : s.choices()) {
            int argb = HudColors.swatch(s, c);
            boolean on = c.equals(value), hover = mx >= x && mx < x + SIZE && my >= cy - SIZE / 2 && my < cy - SIZE / 2 + SIZE;
            int top = cy - SIZE / 2;
            if (on) Gfx.strokeRound(g, x - 2, top - 2, SIZE + 4, SIZE + 4, 5, 1f, active ? t.accentLight : Gfx.scaleAlpha(t.accentLight, 0.4f));
            else if (hover && active) Gfx.strokeRound(g, x - 1, top - 1, SIZE + 2, SIZE + 2, 4, 0.5f, t.text);
            Gfx.fillRound(g, x, top, SIZE, SIZE, 3, active ? argb : Gfx.scaleAlpha(argb, 0.4f));
            Gfx.strokeRound(g, x, top, SIZE, SIZE, 3, 0.5f, t.border);
            x += SIZE + GAP;
        }
    }

    /** The choice under {@code mx}, or null when the pointer is between or outside the swatches. */
    public static String at(Setting s, int right, int cy, double mx, double my) {
        if (my < cy - SIZE / 2 - 2 || my >= cy + SIZE / 2 + 3) return null;
        int x = left(s, right);
        for (String c : s.choices()) {
            if (mx >= x - 1 && mx < x + SIZE + 1) return c;
            x += SIZE + GAP;
        }
        return null;
    }
}
