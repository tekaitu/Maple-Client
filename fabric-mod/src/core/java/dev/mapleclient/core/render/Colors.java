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

    /** Text or icon colour with the stronger WCAG contrast against {@code background}. */
    public static int onColor(int background) {
        double bg = relativeLuminance(background);
        double dark = relativeLuminance(0xFF14161A);
        double darkContrast = (bg + 0.05) / (dark + 0.05);
        double whiteContrast = 1.05 / (bg + 0.05);
        return darkContrast >= whiteContrast ? 0xFF14161A : 0xFFFFFFFF;
    }

    /** The WCAG contrast of two colours, 1 (the same) to 21 (black and white). Alpha is ignored. */
    public static double contrast(int a, int b) {
        double x = relativeLuminance(a), y = relativeLuminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    /** This colour, made darker or lighter until it can be read on {@code background}. Colours that can be read already stay as they are. */
    public static int readable(int argb, int background) {
        int towards = Colors.withAlpha(onColor(background) == 0xFFFFFFFF ? 0xFFFFFF : 0, alpha(argb));
        int color = argb;
        for (int step = 1; step <= 10 && contrast(color, background) < 4.5; step++) color = mix(argb, towards, step / 10f);
        return color;
    }

    private static double relativeLuminance(int argb) {
        double r = linear((argb >> 16) & 255), g = linear((argb >> 8) & 255), b = linear(argb & 255);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linear(int channel) {
        double s = channel / 255.0;
        return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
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
