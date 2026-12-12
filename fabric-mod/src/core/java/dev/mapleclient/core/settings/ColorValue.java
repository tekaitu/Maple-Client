package dev.mapleclient.core.settings;

import dev.mapleclient.core.hud.HudColors;

/**
 * A free colour as a setting value: {@code #RRGGBB}. Older configs stored a colour <em>name</em> ("Red", "Maple"); those are still
 * understood and turn into the matching hex value the first time the setting is read, so no saved choice is lost.
 */
public final class ColorValue {
    private ColorValue() { }

    /** The RGB (0..0xFFFFFF) a stored value stands for, or -1 when it is neither a hex colour nor a known old colour name. */
    public static int parse(String raw) { return parse(raw, false); }

    /** As {@link #parse(String)}; {@code background} picks the old background names ("Graphite", "Navy") over the old text names. */
    public static int parse(String raw, boolean background) {
        if (raw == null) return -1;
        String s = raw.trim();
        if (s.length() == 7 && s.charAt(0) == '#') {
            try { return Integer.parseInt(s.substring(1), 16) & 0xFFFFFF; } catch (NumberFormatException e) { return -1; }
        }
        int legacy = HudColors.legacyRgb(s, background);
        return legacy >= 0 || background ? legacy : dev.mapleclient.core.theme.Appearance.legacyAccentRgb(s);
    }

    /** {@code #RRGGBB} in upper case. */
    public static String hex(int rgb) {
        String h = Integer.toHexString(rgb & 0xFFFFFF).toUpperCase(java.util.Locale.ROOT);
        StringBuilder sb = new StringBuilder("#");
        for (int i = h.length(); i < 6; i++) sb.append('0');
        return sb.append(h).toString();
    }

    /** Hue (0..360), saturation and brightness (0..1) of an RGB colour. */
    public static float[] toHsv(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min, h;
        if (d == 0) h = 0;
        else if (max == r) h = 60f * (((g - b) / d) % 6f);
        else if (max == g) h = 60f * ((b - r) / d + 2f);
        else h = 60f * ((r - g) / d + 4f);
        if (h < 0) h += 360f;
        return new float[] {h, max == 0 ? 0 : d / max, max};
    }

    /** RGB (0..0xFFFFFF) for hue 0..360 and saturation and brightness 0..1. */
    public static int fromHsv(float h, float s, float v) {
        h = ((h % 360f) + 360f) % 360f;
        s = Math.max(0, Math.min(1, s)); v = Math.max(0, Math.min(1, v));
        float c = v * s, x = c * (1 - Math.abs((h / 60f) % 2f - 1)), m = v - c, r, g, b;
        if (h < 60) { r = c; g = x; b = 0; }
        else if (h < 120) { r = x; g = c; b = 0; }
        else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; }
        else if (h < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        return (Math.round((r + m) * 255) << 16) | (Math.round((g + m) * 255) << 8) | Math.round((b + m) * 255);
    }
}
