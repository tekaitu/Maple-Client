package dev.mapleclient.core.hud;

import dev.mapleclient.core.settings.ColorValue;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.theme.Brand;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** HUD colours. Colours are free (#RRGGBB); the old named colours below are only understood so saved configs keep their choice. */
public final class HudColors {
    private HudColors() { }

    public static final String WHITE = "White";
    public static final List<String> NAMES = Collections.unmodifiableList(Arrays.asList(WHITE, "Maple", "Peach", "Yellow", "Green", "Red", "Blue", "Grey", "Black"));
    private static final int[] VALUES = {0xFFFFFFFF, Brand.MAIN, Brand.LIGHTER, 0xFFFFD54A, 0xFF5BD97A, 0xFFFF5A5A, 0xFF5AA9FF, 0xFFB0B0B0, 0xFF111111};

    public static final String BLACK = "Black";
    /** Background colours (the opacity is a separate option), darkest first so the default reads like the old look. */
    public static final List<String> BACKGROUNDS = Collections.unmodifiableList(Arrays.asList("Black", "Graphite", "Maple", "Navy", "Forest", "Wine", "White"));
    private static final int[] BACKGROUND_VALUES = {0xFF000000, 0xFF1B1E24, Brand.DARKER, 0xFF14284B, 0xFF123524, 0xFF4A1626, 0xFFF2F2F2};

    /** The "Background colour" option: a free colour, black by default. */
    public static Setting backgroundSetting() {
        return Setting.color("bgcolor", "Background colour", "Colour of the panel behind the text. The opacity is set separately.", "#000000")
            .requires("background", "true").group("Appearance");
    }

    /** Opaque RGB for a background colour value (hex, or an old colour name); anything unknown is black. */
    public static int background(String value) {
        int rgb = ColorValue.parse(value, true);
        return rgb < 0 ? BACKGROUND_VALUES[0] : 0xFF000000 | rgb;
    }

    /** The shared "Text colour" option: a free colour, white by default. */
    public static Setting setting() {
        return Setting.color("color", "Text colour", "Colour of the text.", "#FFFFFF").group("Text");
    }

    /** A colour option with its own label, for modules whose colour is not text (a crosshair, for example). */
    public static Setting setting(String label, String hint) { return setting(label, hint, "#FFFFFF"); }

    /** A colour option with its own label and default ({@code #RRGGBB}). */
    public static Setting setting(String label, String hint, String defaultHex) {
        return Setting.color("color", label, hint, defaultHex);
    }

    /** RGB of an old colour name from before colours were free ("Red", "Maple", "Graphite"), or -1 when it is not one. */
    public static int legacyRgb(String name, boolean background) {
        int i = background ? BACKGROUNDS.indexOf(name) : NAMES.indexOf(name);
        if (i >= 0) return (background ? BACKGROUND_VALUES[i] : VALUES[i]) & 0xFFFFFF;
        i = background ? NAMES.indexOf(name) : BACKGROUNDS.indexOf(name);
        return i < 0 ? -1 : (background ? VALUES[i] : BACKGROUND_VALUES[i]) & 0xFFFFFF;
    }

    /** Opaque ARGB for a colour value (hex, or an old colour name); anything unknown is white. */
    public static int argb(String value) {
        int rgb = ColorValue.parse(value);
        return rgb < 0 ? VALUES[0] : 0xFF000000 | rgb;
    }
}
