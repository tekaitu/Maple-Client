package dev.mapleclient.core.theme;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.settings.ColorValue;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The Appearance page: how the menus and widgets look. Every option is a normal setting stored under {@code mod.appearance.<key>}, so it
 * is saved with profiles and share codes like any other, and {@link #theme} resolves the current choices to a {@link MapleTheme}
 * on every call (cheaply, with a one-entry cache), so a change is visible the moment it is made.
 * <ul>
 * <li>Theme: the surface palette (Maple, Graphite, Midnight, Glass). All are dark so white text stays readable.</li>
 * <li>Accent: the highlight colour. Maple orange is the default; the others are for players who want a different one.</li>
 * <li>Text colour, UI font (Maple's own or Minecraft's), menu opacity, screen dim and background blur.</li>
 * </ul>
 */
public final class Appearance {
    private Appearance() { }

    public static final String ID = "appearance";
    private static final int GLASS = 4; // index of "Glass" in THEMES

    public static final String[] THEMES = {"Maple", "Dark", "Graphite", "Midnight", "Glass"};
    /** The old named accents; only understood so a saved choice keeps its colour. The accent is a free colour now. */
    private static final String[] OLD_ACCENTS = {"Maple", "Ocean", "Forest", "Violet", "Rose", "Gold"};
    public static final String[] TEXTS = {"White", "Warm", "Cool", "Soft"};
    public static final String[] FONTS = {"Maple", "Minecraft"};
    public static final String BLUR_OFF = "Off", BLUR_HUD = "HUD editor", BLUR_ALL = "All menus";
    public static final String[] BLURS = {BLUR_OFF, BLUR_HUD, BLUR_ALL};

    // panel / popup RGB and the white-ish tint used for rows, per theme (same order as THEMES)
    private static final int[] PANEL = {0x14161A, 0x0E1015, 0x1E1E1E, 0x0D1530, 0x0F141B};
    private static final int[] POPUP = {0x181A1F, 0x151820, 0x242424, 0x121B3A, 0x20252E};
    private static final int[] TINT = {0xFFFFFF, 0xE6ECFF, 0xFFFFFF, 0x9DB8FF, 0xFFFFFF};
    private static final int[] PANEL_ALPHA_SCALE = {100, 100, 100, 100, 62}; // Glass is airier at the same opacity setting
    private static final int[] OLD_ACCENT_RGB = {Brand.MAIN, 0xFF2E8BE6, 0xFF2FA866, 0xFF8A5CE0, 0xFFE0508C, 0xFFD9A21B};
    private static final int[] TEXT_COLOR = {0xFFFFFFFF, 0xFFFFF0E3, 0xFFE4EEFF, 0xFFE3E3E3};

    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("theme", "Theme", "The colours of every menu surface. All themes are dark so text stays readable.", "Maple", THEMES).group("Look"),
        Setting.color("accent", "Accent colour", "Highlights: selected tabs, switches, sliders and primary buttons. Any colour.", ColorValue.hex(Brand.MAIN)).group("Look"),
        Setting.choice("textcolor", "Text colour", "The colour of the text in menus.", "White", TEXTS).group("Look"),
        Setting.choice("font", "Font", "Maple's own UI font, or the Minecraft font, for menus and widgets.", "Maple", FONTS).group("Look"),
        Setting.slider("menuopacity", "Menu opacity", "How solid the menu panels are. Menus are solid by default; lower lets more of the game show through.", 100, 15, 100, 5, "%").group("Transparency"),
        Setting.slider("dim", "Screen dim", "How much the game is darkened behind menus (in a world).", 30, 0, 60, 5, "%").group("Transparency"),
        Setting.choice("blur", "Blur game background", "Blur the game behind the HUD editor, or behind every menu. The Glass theme blurs behind menus unless this is Off. Needs Menu Background Blurriness above 0 in Video Settings.", BLUR_HUD, BLURS).group("Background")));

    /** The Appearance options, in display order. */
    public static List<Setting> settings() { return SETTINGS; }

    /** RGB of an old named accent ("Ocean"), or -1. */
    public static int legacyAccentRgb(String name) {
        for (int i = 0; i < OLD_ACCENTS.length; i++) if (OLD_ACCENTS[i].equals(name)) return OLD_ACCENT_RGB[i] & 0xFFFFFF;
        return -1;
    }

    private static String get(MapleConfig c, String key) { return ModSettings.get(c, ID, SETTINGS, key); }
    private static int index(String[] names, String value) { for (int i = 0; i < names.length; i++) if (names[i].equals(value)) return i; return 0; }

    /** Resolved choices as one string, to detect a change cheaply. */
    private static String key(MapleConfig c) {
        return get(c, "theme") + '|' + get(c, "accent") + '|' + get(c, "textcolor") + '|' + get(c, "menuopacity") + '|' + get(c, "dim");
    }

    private static volatile String cachedKey;
    private static volatile MapleTheme cached;

    /** The look the player chose. With every option at its default this equals {@link MapleTheme#DARK}. */
    public static MapleTheme theme(MapleConfig config) {
        if (config == null) return MapleTheme.DARK;
        String k = key(config);
        MapleTheme t = cached;
        if (t != null && k.equals(cachedKey)) return t;
        t = build(index(THEMES, get(config, "theme")), 0xFF000000 | ColorValue.parse(get(config, "accent")), index(TEXTS, get(config, "textcolor")),
            Integer.parseInt(get(config, "menuopacity")), Integer.parseInt(get(config, "dim")));
        cached = t;
        cachedKey = k;
        return t;
    }

    static MapleTheme build(int theme, int accentBase, int text, int menuOpacity, int dim) {
        MapleTheme base = MapleTheme.DARK;
        int panelAlpha = Math.round(255f * menuOpacity / 100f * PANEL_ALPHA_SCALE[theme] / 100f);
        int panel = Colors.withAlpha(0xFF000000 | PANEL[theme], panelAlpha);
        int tint = TINT[theme];
        boolean glass = theme == GLASS;
        int surface = Colors.withAlpha(tint, glass ? 0x16 : 0x1A), surfaceHover = Colors.withAlpha(tint, glass ? 0x30 : 0x2B);
        int field = base.field, fieldHover = Colors.withAlpha(tint, 0x26);
        int popup = Colors.withAlpha(0xFF000000 | POPUP[theme], glass ? 0xDA : 0xF2);
        int border = Colors.withAlpha(tint, glass ? 0x3C : 0x1F); // glass has a visible rim
        boolean brand = accentBase == Brand.MAIN;   // the Maple orange keeps its hand-picked lighter and darker grades
        int accentLight = brand ? Brand.LIGHT : Colors.mix(accentBase, 0xFFFFFFFF, 0.25f);
        int accentDark = brand ? Brand.DARK : Colors.mix(accentBase, 0xFF000000, 0.35f);
        int textColor = TEXT_COLOR[text];
        int muted = text == 0 ? base.muted : Colors.mix(textColor, 0xFF8A8F98, 0.35f);
        int overlay = Colors.withAlpha(0xFF000000, Math.round(255f * dim / 100f));
        return new MapleTheme(overlay, panel, surface, border, accentBase, accentLight, accentDark, textColor, muted, base.good, surfaceHover, field, fieldHover, popup, glass);
    }

    /** True when menus and widgets use the Minecraft font instead of Maple's UI font. */
    public static boolean minecraftFont(MapleConfig config) { return config != null && get(config, "font").equals("Minecraft"); }
    public static boolean blurHudEditor(MapleConfig config) { return config != null && !get(config, "blur").equals(BLUR_OFF); }
    /** Menus blur the game behind them when asked to ("All menus"), and by default with the Glass theme unless blur is Off. */
    public static boolean blurMenus(MapleConfig config) {
        if (config == null) return false;
        String blur = get(config, "blur");
        return blur.equals(BLUR_ALL) || (glass(config) && !blur.equals(BLUR_OFF));
    }
    public static boolean glass(MapleConfig config) { return config != null && index(THEMES, get(config, "theme")) == GLASS; }

    /**
     * Synchronizes theme and accent color supplied by the Maple Launcher when starting Minecraft.
     * Applies changes whenever the launcher's theme/accent pair changed since the last launch so
     * Launcher Appearance selections flow seamlessly into the in-game Click GUI without clobbering
     * subsequent in-game edits during the same configuration.
     */
    public static void syncFromLauncher(MapleConfig config, String launcherTheme, String launcherAccent) {
        if (config == null) return;
        String normTheme = launcherTheme == null ? "" : launcherTheme.trim().toLowerCase();
        String mappedTheme;
        if ("dark".equals(normTheme)) mappedTheme = "Dark";
        else if ("colorful".equals(normTheme)) mappedTheme = "Midnight";
        else if ("light".equals(normTheme)) mappedTheme = "Glass";
        else mappedTheme = "Maple";
        String rawAccent = launcherAccent == null ? "" : launcherAccent.trim();
        String mappedAccent = rawAccent.isEmpty() ? "" : ColorValue.hex(ColorValue.parse(rawAccent));
        String key = mappedTheme + "|" + mappedAccent;
        String lastKey = config.getString("appearance.lastLauncherKey", "");
        if (key.equals(lastKey)) return;
        if (!normTheme.isEmpty()) {
            config.put("mod.appearance.theme", mappedTheme);
        }
        if (!mappedAccent.isEmpty()) {
            config.put("mod.appearance.accent", mappedAccent);
        }
        config.put("appearance.lastLauncherKey", key);
        cached = null;
        cachedKey = null;
    }
}
