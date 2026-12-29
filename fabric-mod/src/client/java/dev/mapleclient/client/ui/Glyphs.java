package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.render.ModIcons;
import net.minecraft.client.gui.GuiGraphics;

/** Static entry point for the Maple glyph sheet; the drawing itself is {@code McCanvas.icon}. Indices live in {@code dev.mapleclient.core.render.Icons}. */
public final class Glyphs {
    private Glyphs() { }

    public static void draw(GuiGraphics g, int glyph, int x, int y, int size, int color) { McCanvas.of(g).icon(glyph, x, y, size, color); }

    /** The large icon of a mod: lines in one colour, details in another. */
    public static void mod(GuiGraphics g, int glyph, int x, int y, int size, int lines, int details) {
        draw(g, ModIcons.LINES + glyph, x, y, size, lines);
        draw(g, ModIcons.DETAILS + glyph, x, y, size, details);
    }
}
