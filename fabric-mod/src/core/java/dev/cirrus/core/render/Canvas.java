package dev.cirrus.core.render;

import dev.cirrus.core.text.TextStyle;

/**
 * Cirrus' rendering abstraction. Core draws every Cirrus surface through this interface and never touches Minecraft, OpenGL or a
 * windowing library. Each Minecraft version provides one implementation on top of that version's own GUI pipeline, so Cirrus
 * does not run a renderer of its own and keeps working when Mojang changes the graphics backend underneath.
 *
 * <p>Coordinate spaces: {@link #fill}, {@link #cornerMask} use the <em>current space</em>, which is GUI units normally and
 * physical screen pixels between {@link #beginPixels()} and {@link #endPixels()}. {@link #icon}, {@link #text}, {@link #pushClip}
 * always use GUI units. Implementations are used from the render thread only.
 */
public interface Canvas {
    /** Physical pixels per GUI unit (at least 1). */
    int scale();

    /** Switches the current space to physical pixels. Must be balanced by {@link #endPixels()}; calls do not nest. */
    void beginPixels();

    void endPixels();

    /** Fills {@code [x0, x1) x [y0, y1)} with an ARGB colour. */
    void fill(int x0, int y0, int x1, int y1, int argb);

    /**
     * Draws one quadrant of the anti-aliased corner mask (see {@link CornerMask}) at {@code (x, y)}, {@code r x r} in size.
     * {@code qx, qy} are 0 or 1: 0,0 top-left, 1,0 top-right, 0,1 bottom-left, 1,1 bottom-right. {@code t == 0} is a filled disc.
     */
    void cornerMask(int r, int t, int qx, int qy, int x, int y, int argb);

    /** One glyph of the Cirrus icon sheet (see {@link Icons}), tinted, {@code size x size} GUI units. */
    void icon(int index, int x, int y, int size, int argb);

    /**
     * One glyph of the full-colour icon sheet ({@link IconColors}), drawn in its own colours and shading, {@code size x size} GUI units.
     * {@code alpha} (0-255) fades it. Canvases without a colour sheet fall back to the tinted white glyph.
     */
    default void colorIcon(int index, int x, int y, int size, int alpha) { icon(index, x, y, size, (alpha << 24) | 0xFFFFFF); }

    /**
     * Draws the game's own icon for a potion effect ({@code sprite} is its short id such as {@code speed}) at {@code (x, y)},
     * {@code size x size} GUI units. Returns false when this canvas has no such icons, so the caller can leave the slot empty.
     */
    default boolean effectIcon(String sprite, int x, int y, int size) { return false; }

    void text(String text, TextStyle style, int x, int y, int argb, boolean shadow);

    /**
     * Draws everything until {@link #popTransform()} translated to {@code (x, y)} and scaled uniformly by {@code scale}, in the
     * current space; drawing at {@code (0, 0)} then lands on {@code (x, y)}. Transforms nest and must be balanced.
     */
    void pushTransform(float x, float y, float scale);

    void popTransform();

    /** Restricts drawing to a rectangle until {@link #popClip()}. Clips nest: the visible area is the intersection. */
    void pushClip(int x, int y, int w, int h);

    void popClip();
}
