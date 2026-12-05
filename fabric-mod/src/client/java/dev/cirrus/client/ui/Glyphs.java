package dev.cirrus.client.ui;

import dev.cirrus.client.render.McCanvas;
import net.minecraft.client.gui.GuiGraphics;

/** Static entry point for the Cirrus glyph sheet; the drawing itself is {@code McCanvas.icon}. Indices live in {@code dev.cirrus.core.render.Icons}. */
public final class Glyphs {
    private Glyphs() { }

    public static void draw(GuiGraphics g, int glyph, int x, int y, int size, int color) { McCanvas.of(g).icon(glyph, x, y, size, color); }

    /** The glyph in its own colours and shading (feature icons: modules, categories, the main menu). {@code alpha} is 0-255. */
    public static void drawColor(GuiGraphics g, int glyph, int x, int y, int size, int alpha) { McCanvas.of(g).colorIcon(glyph, x, y, size, alpha); }
}
