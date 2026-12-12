package dev.mapleclient.core.render;

/** Packed ARGB colour helpers. */
public final class Colors {
    private Colors() { }

    public static int alpha(int argb) { return argb >>> 24; }

    /** Perceived brightness of an RGB colour, 0 (black) to 1 (white); alpha is ignored. */
    public static float luminance(int argb) {
        float r = ((argb >> 16) & 255) / 255f, g = ((argb >> 8) & 255) / 255f, b = (argb & 255) / 255f;
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    /** Text or icon colour that stays readable on top of {@code background}: near-black on light colours, white on dark ones. */
    public static int onColor(int background) { return luminance(background) > 0.6f ? 0xFF14161A : 0xFFFFFFFF; }
    public static int withAlpha(int argb, int a) { return (Math.max(0, Math.min(255, a)) << 24) | (argb & 0xFFFFFF); }
    public static int scaleAlpha(int argb, float f) { return withAlpha(argb, Math.round(alpha(argb) * f)); }

    /** Linear blend of two ARGB colours; {@code t} is clamped to 0..1. */
    public static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = Math.round(((a >>> 24) & 255) * (1 - t) + ((b >>> 24) & 255) * t);
        int r = Math.round(((a >>> 16) & 255) * (1 - t) + ((b >>> 16) & 255) * t);
        int g = Math.round(((a >>> 8) & 255) * (1 - t) + ((b >>> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return aa << 24 | r << 16 | g << 8 | bl;
    }
}
