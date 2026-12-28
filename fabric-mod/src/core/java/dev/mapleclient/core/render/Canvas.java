package dev.mapleclient.core.render;

import dev.mapleclient.core.text.TextStyle;

/**
 * Maple' rendering abstraction. Core draws every Maple surface through this interface and never touches Minecraft, OpenGL or a
 * windowing library. Each Minecraft version provides one implementation on top of that version's own GUI pipeline, so Maple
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

    /** One glyph of the Maple icon sheet (see {@link Icons}), tinted, {@code size x size} GUI units. */
    void icon(int index, int x, int y, int size, int argb);


    /**
     * Draws the game's own icon for a potion effect ({@code sprite} is its short id such as {@code speed}) at {@code (x, y)},
     * {@code size x size} GUI units. Returns false when this canvas has no such icons, so the caller can leave the slot empty.
     */
    default boolean effectIcon(String sprite, int x, int y, int size) { return false; }

    /** Draws a {@link dev.mapleclient.core.module.ItemInfo#stack()} as the game shows items in a slot, 16 x 16 GUI units. */
    default void item(Object stack, int x, int y) { }

    void text(String text, TextStyle style, int x, int y, int argb, boolean shadow);

    /** Draws text the game supplied, in its own font and with its own colours; white where it has none. A plain string may carry formatting codes. */
    default void gameText(Object text, int x, int y, boolean shadow) { text(String.valueOf(text), TextStyle.HUD, x, y, 0xFFFFFFFF, shadow); }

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
