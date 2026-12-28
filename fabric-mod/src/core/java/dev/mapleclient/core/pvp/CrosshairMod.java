package dev.mapleclient.core.pvp;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudColors;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Restyles the crosshair. With the default "Native" shape it is the game's own crosshair, drawn by the game with the same sprite and
 * quality, only tinted and scaled, so turning the module on changes nothing until you change a setting. The other shapes replace the
 * game's crosshair with a drawn one (cross, dot, circle) with their own size, thickness, gap and outline.
 */
public final class CrosshairMod implements MapleMod {
    public static final String NATIVE = "Native", CROSS = "Cross", DOT = "Dot", CIRCLE = "Circle", CROSS_DOT = "Cross and dot";
    private static final String AS_GAME = "Like the game";
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("style", "Shape", "Native is the game's own crosshair, restyled. The others replace it with a drawn shape.", NATIVE, NATIVE, CROSS, DOT, CIRCLE, CROSS_DOT).group("Style"),
        HudColors.setting("Colour", "Colour of the crosshair.").group("Style"),
        Setting.slider("scale", "Native size", "Size of the game's own crosshair. 100% is its normal size.", 100, 50, 300, 10, "%").requires("style", NATIVE).group("Style"),
        Setting.toggle("blend", "Invert like the game", "The game's crosshair inverts the colours behind it so it shows on any background. Off draws the plain colour.", true).requires("style", NATIVE).group("Style"),
        Setting.slider("size", "Size", "Length of each arm, or the radius of the circle.", 5, 1, 20, 1, "").requires("style", "!" + NATIVE).group("Style"),
        Setting.slider("thickness", "Thickness", "Width of the lines. 1 matches the game's own crosshair.", 1, 1, 5, 1, "").requires("style", "!" + NATIVE).group("Style"),
        Setting.slider("gap", "Centre gap", "Empty space in the middle of a cross. 0 matches the game's own crosshair.", 0, 0, 10, 1, "").requires("style", "!" + NATIVE).group("Style"),
        Setting.slider("opacity", "Opacity", "How solid the crosshair is.", 100, 20, 100, 5, "%").group("Style"),
        Setting.toggle("outline", "Outline", "Thin dark outline so it stays visible on bright backgrounds. The game's own crosshair has none.", false).requires("style", "!" + NATIVE).group("Style"),
        Setting.choice("third", "In third person", "Whether you see it while you look at yourself. Minecraft 1.8.9 shows it then, newer versions hide it.", AS_GAME, AS_GAME, "Show", "Hide").group("Style")));

    public String id() { return "crosshair"; }
    public String name() { return "Custom Crosshair"; }
    public String description() { return "Style, colour and size of the crosshair."; }
    public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.CROSSHAIR; }
    @Override public List<Setting> settings() { return SETTINGS; }

    private static String opt(MapleConfig c, String k) { return ModSettings.get(c, "crosshair", SETTINGS, k); }
    private static int num(MapleConfig c, String k) { return ModSettings.number(c, "crosshair", SETTINGS, k); }

    /** True when the game's own crosshair is kept and only restyled. */
    public static boolean isNative(MapleConfig c) { return NATIVE.equals(opt(c, "style")); }
    /** Size of the game's own crosshair as a factor (1 = normal). */
    public static float nativeScale(MapleConfig c) { return num(c, "scale") / 100f; }
    /** Whether the game's inverting blend is kept (true) or the plain colour is drawn (false). */
    public static boolean nativeBlend(MapleConfig c) { return "true".equals(opt(c, "blend")); }
    /** Whether it is drawn in third person. {@code game} is what this version of the game does. */
    public static boolean inThirdPerson(MapleConfig c, boolean game) {
        String choice = opt(c, "third");
        return AS_GAME.equals(choice) ? game : "Show".equals(choice);
    }
    /** The chosen colour with the chosen opacity, as ARGB. */
    public static int argb(MapleConfig c) { return Colors.withAlpha(HudColors.argb(opt(c, "color")), Math.round(255 * num(c, "opacity") / 100f)); }

    /** Draws a custom-shaped crosshair centred on (cx, cy) in GUI units. */
    public static void draw(Canvas g, int cx, int cy, MapleConfig c) {
        draw(g, cx, cy, opt(c, "style"), num(c, "size"), num(c, "thickness"), num(c, "gap"), argb(c), "true".equals(opt(c, "outline")));
    }

    /** Draws a crosshair preview from explicit values without changing or persisting the player's settings. */
    public static void draw(Canvas g, int cx, int cy, String style, int size, int t, int gap, int color, boolean outline) {
        if (NATIVE.equals(style)) style = CROSS;   // a canvas cannot draw the game's own sprite; callers handle Native themselves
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
