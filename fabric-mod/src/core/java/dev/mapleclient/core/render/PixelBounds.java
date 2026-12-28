package dev.mapleclient.core.render;

/** Arithmetic for hosts that track drawn areas in whole GUI units while Maple draws in screen pixels. */
public final class PixelBounds {
    private PixelBounds() { }

    /**
     * Where to cut the pixel span {@code from..to} so that "start rounded down, size rounded up" covers each part, or {@code to}
     * when the whole span is already covered.
     */
    public static int cut(int from, int to, int scale) {
        if (to <= from) return to;
        int start = Math.floorDiv(from, scale);
        int size = -Math.floorDiv(from - to, scale);
        return (start + size) * scale >= to ? to : Math.floorDiv(to, scale) * scale;
    }
}
