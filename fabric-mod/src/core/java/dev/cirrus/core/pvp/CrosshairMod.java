package dev.cirrus.core.pvp;

import dev.cirrus.core.config.CirrusConfig;
import dev.cirrus.core.hud.HudColors;
import dev.cirrus.core.module.CirrusMod;
import dev.cirrus.core.module.ModCategory;
import dev.cirrus.core.render.Canvas;
import dev.cirrus.core.render.Colors;
import dev.cirrus.core.render.Icons;
import dev.cirrus.core.render.Shapes;
import dev.cirrus.core.settings.ModSettings;
import dev.cirrus.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Restyles the crosshair. With the default "Native" shape it is the game's own crosshair, drawn by the game with the same sprite and
 * quality, only tinted and scaled, so turning the module on changes nothing until you change a setting. The other shapes replace the
 * game's crosshair with a drawn one (cross, dot, circle) with their own size, thickness, gap and outline.
 */
public final class CrosshairMod implements CirrusMod {
    public static final String NATIVE = "Native", CROSS = "Cross", DOT = "Dot", CIRCLE = "Circle", CROSS_DOT = "Cross and dot";
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("style", "Shape", "Native is the game's own crosshair, restyled. The others replace it with a drawn shape.", NATIVE, NATIVE, CROSS, DOT, CIRCLE, CROSS_DOT).group("Style"),
        HudColors.setting("Colour", "Colour of the crosshair.").group("Style"),
        Setting.slider("scale", "Native size", "Size of the game's own crosshair. 100% is its normal size.", 100, 50, 300, 10, "%").requires("style", NATIVE).group("Style"),
        Setting.toggle("blend", "Invert like the game", "The game's crosshair inverts the colours behind it so it shows on any background. Off draws the plain colour.", true).requires("style", NATIVE).group("Style"),
        Setting.slider("size", "Size", "Length of each arm, or the radius of the circle.", 5, 1, 20, 1, "").requires("style", "!" + NATIVE).group("Style"),
        Setting.slider("thickness", "Thickness", "Width of the lines. 1 matches the game's own crosshair.", 1, 1, 5, 1, "").requires("style", "!" + NATIVE).group("Style"),
        Setting.slider("gap", "Centre gap", "Empty space in the middle of a cross. 0 matches the game's own crosshair.", 0, 0, 10, 1, "").requires("style", "!" + NATIVE).group("Style"),
        Setting.slider("opacity", "Opacity", "How solid the crosshair is.", 100, 20, 100, 5, "%").group("Style"),
        Setting.toggle("outline", "Outline", "Thin dark outline so it stays visible on bright backgrounds. The game's own crosshair has none.", false).requires("style", "!" + NATIVE).group("Style")));

    public String id() { return "crosshair"; }
    public String name() { return "Custom Crosshair"; }
    public String description() { return "Style, colour and size of the crosshair."; }
    public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.CROSSHAIR; }
    @Override public List<Setting> settings() { return SETTINGS; }

    private static String opt(CirrusConfig c, String k) { return ModSettings.get(c, "crosshair", SETTINGS, k); }
    private static int num(CirrusConfig c, String k) { return ModSettings.number(c, "crosshair", SETTINGS, k); }

    /** True when the game's own crosshair is kept and only restyled. */
    public static boolean isNative(CirrusConfig c) { return NATIVE.equals(opt(c, "style")); }
    /** Size of the game's own crosshair as a factor (1 = normal). */
    public static float nativeScale(CirrusConfig c) { return num(c, "scale") / 100f; }
    /** Whether the game's inverting blend is kept (true) or the plain colour is drawn (false). */
    public static boolean nativeBlend(CirrusConfig c) { return "true".equals(opt(c, "blend")); }
    /** The chosen colour with the chosen opacity, as ARGB. */
    public static int argb(CirrusConfig c) { return Colors.withAlpha(HudColors.argb(opt(c, "color")), Math.round(255 * num(c, "opacity") / 100f)); }

    /** Draws a custom-shaped crosshair centred on (cx, cy) in GUI units. */
    public static void draw(Canvas g, int cx, int cy, CirrusConfig c) {
        String style = opt(c, "style");
        if (NATIVE.equals(style)) style = CROSS;   // a canvas cannot draw the game's own sprite; callers handle Native themselves
        int size = num(c, "size"), t = num(c, "thickness"), gap = num(c, "gap");
        int color = argb(c);
        boolean outline = "true".equals(opt(c, "outline"));
        int half = t / 2;
        int left = cx - half, top = cy - half;
        if (CIRCLE.equals(style)) {
            float r = size + 1f;
            if (outline) Shapes.strokeRound(g, cx - r - 1, cy - r - 1, 2 * r + 2, 2 * r + 2, r + 1, t + 2, Colors.withAlpha(0xFF000000, Colors.alpha(color) / 2));
            Shapes.strokeRound(g, cx - r, cy - r, 2 * r, 2 * r, r, t, color);
            return;
        }
        if (DOT.equals(style) || CROSS_DOT.equals(style)) rect(g, left, top, t, t, color, outline);
        if (CROSS.equals(style) || CROSS_DOT.equals(style)) {
            rect(g, left, top - gap - size, t, size, color, outline);
            rect(g, left, top + t + gap, t, size, color, outline);
            rect(g, left - gap - size, top, size, t, color, outline);
            rect(g, left + t + gap, top, size, t, color, outline);
        }
    }

    private static void rect(Canvas g, int x, int y, int w, int h, int color, boolean outline) {
        if (outline) g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Colors.withAlpha(0xFF000000, Colors.alpha(color) / 2));
        g.fill(x, y, x + w, y + h, color);
    }
}
