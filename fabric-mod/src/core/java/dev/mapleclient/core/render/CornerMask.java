package dev.mapleclient.core.render;

/**
 * Anti-aliased coverage of a disc (thickness 0) or ring, {@code 2r x 2r} pixels. Drawn as four quadrants for the corners of
 * rounded rectangles. Pure maths; the adapter uploads the result as a texture once per (radius, thickness) and caches it.
 */
public final class CornerMask {
    private static final int SAMPLES = 6;
    private CornerMask() { }

    /** Row-major alpha values 0..255, length {@code (2r) * (2r)}. */
    public static int[] alpha(int r, int t) {
        int size = r * 2;
        int[] corner = topLeft(r, t), out = new int[size * size];
        for (int j = 0; j < size; j++) for (int i = 0; i < size; i++) {
            out[j * size + i] = corner[Math.min(j, size - 1 - j) * r + Math.min(i, size - 1 - i)];
        }
        return out;
    }

    /** The top left quarter alone, length {@code r * r}. The others are its mirror images. */
    public static int[] topLeft(int r, int t) {
        int[] out = new int[r * r];
        for (int j = 0; j < r; j++) for (int i = 0; i < r; i++) out[j * r + i] = coverage(r - i, r - j, r, t);
        return out;
    }

    /** Coverage of the pixel whose outer corner is {@code (right, down)} pixels away from the centre. */
    private static int coverage(int right, int down, int r, int t) {
        double near = Math.sqrt((right - 1.0) * (right - 1.0) + (down - 1.0) * (down - 1.0)), far = Math.sqrt((double) right * right + (double) down * down);
        if (near > r || (t > 0 && far < r - t)) return 0;
        if (far <= r && (t == 0 || near >= r - t)) return 255;
        int hit = 0;
        for (int sy = 0; sy < SAMPLES; sy++) for (int sx = 0; sx < SAMPLES; sx++) {
            double dx = right - (sx + 0.5) / SAMPLES, dy = down - (sy + 0.5) / SAMPLES;
            double d = Math.sqrt(dx * dx + dy * dy);
            if (d <= r && (t == 0 || d >= r - t)) hit++;
        }
        return Math.round(255f * hit / (SAMPLES * SAMPLES));
    }
}
