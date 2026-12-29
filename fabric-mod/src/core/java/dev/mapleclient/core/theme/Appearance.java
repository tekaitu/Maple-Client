package dev.mapleclient.core.theme;

import dev.mapleclient.core.compose.HudStage;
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
 * <li>Theme: Website light by default, Website charcoal dark, optional Forest, and retained legacy palettes.</li>
 * <li>Accent: the highlight colour. Maple orange is the default; the others are for players who want a different one.</li>
 * <li>Text colour, UI font (Maple's own or Minecraft's), menu opacity, screen dim and background blur.</li>
 * </ul>
 */
public final class Appearance {
    private Appearance() { }

    public static final String ID = "appearance";
    private static final int DEFAULT = 0;
    private static final int WEBSITE_DARK = 1;
    private static final int LIGHT = 3; // compatibility light preset
    private static final int GLASS = 6; // index of "Liquid Glass" in THEMES

    public static final String[] THEMES = {"Default", "Dark", "Colorful", "Light", "Graphite", "Midnight", "Liquid Glass"};
    /** Primary themes shown first in the Appearance selector; the optional glass theme remains available below. */
    public static final String[] PRIMARY_THEMES = {"Default", "Dark", "Colorful", "Light"};
    /** Preset accent swatch colours matching the Wardrobe circular colour selector. */
    public static final int[] ACCENT_PRESETS = {Brand.MAIN, 0xFFDC2626, 0xFFDB2777, 0xFF7C3AED, 0xFF2563EB, 0xFF16A34A};
    /** The old named accents; only understood so a saved choice keeps its colour. The accent is a free colour now. */
    private static final String[] OLD_ACCENTS = {"Maple", "Ocean", "Forest", "Violet", "Rose", "Gold"};
    public static final String[] TEXTS = {"White", "Warm", "Cool", "Soft"};
    public static final String[] FONTS = {"Maple", "Minecraft"};
    private static final String MAPLE_BACKGROUND = "Maple", GAME_BACKGROUND = "Minecraft";
    public static final String BLUR_OFF = "Off", BLUR_HUD = "HUD editor", BLUR_ALL = "All menus";
    public static final String[] BLURS = {BLUR_OFF, BLUR_HUD, BLUR_ALL};

    // panel / popup RGB and row tint, per theme (same order as THEMES)
    private static final int[] PANEL = {MapleWebsiteTokens.LIGHT_BACKGROUND_PRIMARY & 0xFFFFFF, MapleWebsiteTokens.DARK_BACKGROUND_PRIMARY & 0xFFFFFF, 0x142019, 0xFFF3EC, 0x202329, 0x10172B, 0x10161E};
    private static final int[] POPUP = {MapleWebsiteTokens.LIGHT_SURFACE & 0xFFFFFF, MapleWebsiteTokens.DARK_SURFACE_ELEVATED & 0xFFFFFF, 0x1B2822, 0xFFFFFF, 0x292E35, 0x151E3D, 0x202932};
    private static final int[] TINT = {MapleWebsiteTokens.LIGHT_TEXT_PRIMARY, MapleWebsiteTokens.DARK_TEXT_PRIMARY, 0xCBEAD7, 0x1F2937, 0xFFFFFF, 0x9DB8FF, 0xE4F3FF};
    private static final int[] PANEL_ALPHA_SCALE = {100, 100, 100, 100, 100, 100, 86}; // Glass stays layered and readable over gameplay
    private static final int[] OLD_ACCENT_RGB = {Brand.MAIN, 0xFF2E8BE6, 0xFF2FA866, 0xFF8A5CE0, 0xFFE0508C, 0xFFD9A21B};
    private static final int[] TEXT_COLOR = {MapleWebsiteTokens.DARK_TEXT_PRIMARY, 0xFFFFF0E3, 0xFFE4EEFF, 0xFFE3E3E3};
    private static final int[] LIGHT_TEXT_COLOR = {MapleWebsiteTokens.LIGHT_TEXT_PRIMARY, 0xFF2D2822, 0xFF1F2937, MapleWebsiteTokens.LIGHT_TEXT_SECONDARY};

    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("theme", "Theme", "Light, dark and coloured looks for every Maple screen.", "Default", THEMES)
            .withAliases("Maple", "Default", "Classic", "Default", "Glass", "Liquid Glass", "liquid_glass", "Liquid Glass", "liquid glass", "Liquid Glass")
            .group("Look"),
        Setting.color("accent", "Accent colour", "Highlights: selected tabs, switches, sliders and primary buttons. Any colour.", ColorValue.hex(Brand.MAIN)).group("Look"),
        Setting.toggle("animations", "Animations", "Smooth, clean transitions and hover animations in Maple menus.", true).group("Look"),
        Setting.choice("textcolor", "Text colour", "The colour tone of text in menus.", "White", TEXTS).group("Look"),
        Setting.choice("font", "Font", "Maple's own UI font, or the Minecraft font, for menus and widgets.", "Maple", FONTS).group("Look"),
        Setting.slider("menuopacity", "Menu opacity", "How solid the menu panels are. Menus are solid by default; lower lets more of the game show through.", 100, 15, 100, 5, "%").group("Transparency"),
        Setting.slider("dim", "Screen dim", "How much the game is darkened behind menus (in a world).", 30, 0, 60, 5, "%").group("Transparency"),
        Setting.choice("blur", "Blur game background", "Blur the game behind the HUD editor, or behind every menu. Liquid Glass blurs behind menus unless this is Off. Needs Menu Background Blurriness above 0 in Video Settings.", BLUR_HUD, BLURS).group("Background"),
        Setting.toggle("titlescreen", "Maple title screen", "The first screen of the game in Maple's look. Off shows Minecraft's own, with a Maple Client button in the corner.", true).group("Game menus"),
        Setting.choice("titlebackground", "Title background", "What is behind Maple's title screen: Minecraft's own view, or a sunset at the lake with drifting leaves. With Animations off the lake is a still picture.", GAME_BACKGROUND, new String[] {GAME_BACKGROUND, MAPLE_BACKGROUND}).group("Game menus"),
        Setting.toggle("pausemenu", "Maple pause menu", "The buttons of the pause menu in Maple's look. They do the same as before.", true).group("Game menus"),
        Setting.choice("besidegame", "Widgets beside the game's own", "What a widget does while the scoreboard, boss bars, action bar, effects or hotbar need its place. Your layout is not changed.", HudStage.MOVE, HudStage.MOVE, HudStage.HIDE, HudStage.STAY).group("Game and server elements"),
        Setting.toggle("listbelow", "Player list below boss bars", "Moves the list of players down while boss bars are shown, so that both can be read.", true).group("Game and server elements"),
        Setting.toggle("hidecovered", "Hide widgets behind lists", "Widgets behind the open player list or chat hide until it closes, so that both stay readable.", true).group("Game and server elements")));

    /** The Appearance options, in display order. */
    public static List<Setting> settings() { return SETTINGS; }

    /** Index of a theme name inside {@link #THEMES} (supports legacy aliases "Maple" -> "Default" and "Glass" -> "Liquid Glass"). */
    public static int themeIndex(String name) {
        if (name == null) return 0;
        String clean = name.trim();
        if ("Maple".equalsIgnoreCase(clean) || "Classic".equalsIgnoreCase(clean)) return 0;
        if ("Glass".equalsIgnoreCase(clean) || "Liquid Glass".equalsIgnoreCase(clean) || "liquid_glass".equalsIgnoreCase(clean)) return GLASS;
        for (int i = 0; i < THEMES.length; i++) if (THEMES[i].equalsIgnoreCase(clean)) return i;
        return 0;
    }

    /** Normalized theme label for display/storage. */
    public static String currentThemeName(MapleConfig config) {
        return config == null ? THEMES[0] : get(config, "theme");
    }

    /** Updates the current theme cleanly and invalidates the cache. */
    public static void setTheme(MapleConfig config, String themeName) {
        if (config == null || themeName == null) return;
        ModSettings.set(config, ID, ModSettings.find(SETTINGS, "theme"), themeName);
        cached = null;
    }

    /** Updates the current accent hex cleanly and invalidates the cache. */
    public static void setAccent(MapleConfig config, int argb) {
        if (config == null) return;
        ModSettings.set(config, ID, ModSettings.find(SETTINGS, "accent"), ColorValue.hex(argb));
        cached = null;
    }

    /** Active accent ARGB integer from config. */
    public static int currentAccent(MapleConfig config) {
        return config == null ? Brand.MAIN : (0xFF000000 | ColorValue.parse(get(config, "accent")));
    }

    /** RGB of an old named accent ("Ocean"), or -1. */
    public static int legacyAccentRgb(String name) {
        for (int i = 0; i < OLD_ACCENTS.length; i++) if (OLD_ACCENTS[i].equals(name)) return OLD_ACCENT_RGB[i] & 0xFFFFFF;
        return -1;
    }

    private static String get(MapleConfig c, String key) { return ModSettings.get(c, ID, SETTINGS, key); }
    private static int index(String[] names, String value) { for (int i = 0; i < names.length; i++) if (names[i].equals(value)) return i; return 0; }

    /** The theme of one state of the settings. */
    private static final class Resolved {
        final MapleConfig config;
        final int revision;
        final MapleTheme theme;
        Resolved(MapleConfig config, int revision, MapleTheme theme) { this.config = config; this.revision = revision; this.theme = theme; }
    }
    private static volatile Resolved cached;

    /** The look the player chose. With every option at its default this equals the Website light palette. */
    public static MapleTheme theme(MapleConfig config) {
        if (config == null) return MapleTheme.LIGHT;
        Resolved known = cached;
        int revision = config.revision();
        if (known != null && known.config == config && known.revision == revision) return known.theme;
        MapleTheme t = build(themeIndex(get(config, "theme")), 0xFF000000 | ColorValue.parse(get(config, "accent")), index(TEXTS, get(config, "textcolor")),
            Integer.parseInt(get(config, "menuopacity")), Integer.parseInt(get(config, "dim")), animations(config));
        cached = new Resolved(config, revision, t);
        return t;
    }

    static MapleTheme build(int theme, int accentBase, int text, int menuOpacity, int dim, boolean animations) {
        int panelAlpha = Math.round(255f * menuOpacity / 100f * PANEL_ALPHA_SCALE[theme] / 100f);
        int opaquePanel = 0xFF000000 | PANEL[theme];
        int panel = Colors.withAlpha(opaquePanel, panelAlpha);
        int tint = 0xFF000000 | TINT[theme];
        boolean glass = theme == GLASS;
        boolean websiteLight = theme == DEFAULT || theme == LIGHT;
        boolean websiteDark = theme == WEBSITE_DARK;
        boolean light = websiteLight;
        MapleTheme base = light ? MapleTheme.LIGHT : MapleTheme.DARK;
        int surface = websiteLight ? MapleWebsiteTokens.LIGHT_SURFACE_ELEVATED
            : websiteDark ? MapleWebsiteTokens.DARK_SURFACE
            : glass
            ? Colors.withAlpha(Colors.mix(opaquePanel, tint, 0.22f), 0xC2)
            : Colors.withAlpha(Colors.mix(opaquePanel, tint, light ? 0.08f : 0.10f), panelAlpha);
        int surfaceHover = websiteLight ? MapleWebsiteTokens.LIGHT_BACKGROUND_SECONDARY
            : websiteDark ? MapleWebsiteTokens.DARK_SURFACE_ELEVATED
            : glass
            ? Colors.withAlpha(Colors.mix(opaquePanel, tint, 0.32f), 0xD8)
            : Colors.withAlpha(Colors.mix(opaquePanel, tint, light ? 0.14f : 0.17f), panelAlpha);
        int field = websiteLight ? MapleWebsiteTokens.LIGHT_SURFACE
            : websiteDark ? MapleWebsiteTokens.DARK_BACKGROUND_SECONDARY
            : glass
            ? (light ? 0xFFF0F2F5 : 0xB51C2530)
            : (light ? 0xFFF0F2F5 : Colors.withAlpha(Colors.mix(opaquePanel, 0xFF000000, 0.25f), panelAlpha));
        int fieldHover = websiteLight ? MapleWebsiteTokens.LIGHT_SURFACE_ELEVATED
            : websiteDark ? MapleWebsiteTokens.DARK_SURFACE_ELEVATED
            : glass
            ? Colors.withAlpha(Colors.mix(opaquePanel, tint, 0.28f), 0xD0)
            : (light ? 0xFFE7EAF0 : Colors.withAlpha(Colors.mix(opaquePanel, tint, 0.15f), panelAlpha));
        int popup = websiteLight ? MapleWebsiteTokens.LIGHT_SURFACE
            : websiteDark ? MapleWebsiteTokens.DARK_SURFACE_ELEVATED
            : Colors.withAlpha(0xFF000000 | POPUP[theme], glass ? 0xF0 : 0xFF);
        int border = websiteLight ? MapleWebsiteTokens.LIGHT_BORDER_ARGB
            : websiteDark ? MapleWebsiteTokens.DARK_BORDER_ARGB
            : Colors.withAlpha(TINT[theme], glass ? 0x58 : (light ? 0x33 : 0x1F));
        boolean brand = accentBase == Brand.MAIN;
        int resolvedAccent = websiteDark && brand ? MapleWebsiteTokens.DARK_ACCENT : accentBase;
        int accentLight = websiteLight && brand ? MapleWebsiteTokens.LIGHT_ACCENT_BRIGHT
            : websiteDark && brand ? MapleWebsiteTokens.DARK_ACCENT_BRIGHT
            : brand ? Brand.LIGHT : Colors.mix(accentBase, 0xFFFFFFFF, 0.25f);
        int accentDark = websiteLight && brand ? MapleWebsiteTokens.LIGHT_ACCENT_DEEP
            : websiteDark && brand ? MapleWebsiteTokens.DARK_ACCENT_DEEP
            : brand ? Brand.DARK : Colors.mix(accentBase, 0xFF000000, 0.35f);
        int textColor = light ? LIGHT_TEXT_COLOR[text] : TEXT_COLOR[text];
        int muted = light
            ? (text == 0 ? MapleWebsiteTokens.LIGHT_TEXT_SECONDARY : Colors.mix(textColor, 0xFF758092, 0.45f))
            : (text == 0 ? base.muted : Colors.mix(textColor, 0xFF8A8F98, 0.35f));
        int good = light ? 0xFF327251 : (theme == 2 ? 0xFF79B48D : base.good);
        int overlay = Colors.withAlpha(0xFF000000, Math.round(255f * dim / 100f));
        return new MapleTheme(overlay, panel, surface, border, resolvedAccent, accentLight, accentDark, textColor, muted, good, surfaceHover, field, fieldHover, popup, glass, light, animations);
    }

    /** The themes that differ from each other: "Default" looks exactly like "Light", which says what it is. */
    public static List<String> distinctThemes() { return Arrays.asList(THEMES).subList(1, THEMES.length); }
    /** The one of {@link #distinctThemes} that looks like the current theme. */
    public static String distinctTheme(MapleConfig config) {
        String theme = get(config, "theme");
        return theme.equals(THEMES[DEFAULT]) ? THEMES[LIGHT] : theme;
    }

    /** Four solid colours for the picture of each of {@link #distinctThemes}, with the player's own accent and text colour: background, surface, text and accent. */
    public static int[] themeColours(MapleConfig config) {
        int accent = 0xFF000000 | ColorValue.parse(get(config, "accent")), text = index(TEXTS, get(config, "textcolor"));
        List<String> themes = distinctThemes();
        int[] all = new int[themes.size() * 4];
        for (int i = 0; i < themes.size(); i++) {
            MapleTheme theme = build(themeIndex(themes.get(i)), accent, text, 100, 0, false);
            int background = 0xFF000000 | theme.panel;
            all[i * 4] = background;
            all[i * 4 + 1] = Colors.mix(background, 0xFF000000 | theme.cardSurface, (theme.cardSurface >>> 24) / 255f);
            all[i * 4 + 2] = theme.text;
            all[i * 4 + 3] = theme.accent;
        }
        return all;
    }

    /** Palette summary for Theme preview cards: {panelRgb, popupRgb, cardRgb, textRgb, isLight(0/1), isGlass(0/1)}. */
    public static int[] previewColors(int themeIndex) {
        int i = Math.max(0, Math.min(THEMES.length - 1, themeIndex));
        boolean light = i == DEFAULT || i == LIGHT;
        boolean glass = i == GLASS;
        int panelRgb = 0xFF000000 | PANEL[i];
        int popupRgb = 0xFF000000 | POPUP[i];
        int cardRgb = glass ? 0x8A232B38 : (light ? 0xFFFFFFFF : Colors.mix(panelRgb, MapleDesignTokens.MAPLE_GRAPHITE_SURFACE, 0.45f));
        int textRgb = light ? 0xFF2D2822 : 0xFFE5E7EB;
        return new int[] {panelRgb, popupRgb, cardRgb, textRgb, light ? 1 : 0, glass ? 1 : 0};
    }

    /** False when the player wants Minecraft's own title screen. */
    public static boolean titleScreen(MapleConfig config) { return config == null || !"false".equals(get(config, "titlescreen")); }
    /** True when the player chose Maple's background for its title screen; Minecraft's own is the default. */
    public static boolean titleBackground(MapleConfig config) { return config != null && MAPLE_BACKGROUND.equals(get(config, "titlebackground")); }
    /** False when the pause menu keeps Minecraft's own buttons. */
    public static boolean pauseMenu(MapleConfig config) { return config == null || !"false".equals(get(config, "pausemenu")); }
    /** What a widget does when the game or the server needs its place: one of the {@link HudStage} choices. */
    public static String besideGame(MapleConfig config) { return config == null ? HudStage.MOVE : get(config, "besidegame"); }
    /** Whether widgets hide behind the player list and the open chat. */
    public static boolean hideCovered(MapleConfig config) { return config == null || !"false".equals(get(config, "hidecovered")); }
    /** Whether the player list opens below the boss bars. */
    public static boolean listBelowBossBars(MapleConfig config) { return config == null || !"false".equals(get(config, "listbelow")); }
    public static boolean animations(MapleConfig config) { return config == null || !"false".equals(get(config, "animations")); }
    /** True when menus and widgets use the Minecraft font instead of Maple's UI font. */
    public static boolean minecraftFont(MapleConfig config) { return config != null && get(config, "font").equals("Minecraft"); }
    public static boolean blurHudEditor(MapleConfig config) { return config != null && !get(config, "blur").equals(BLUR_OFF); }
    /** Menus blur the game behind them when asked to ("All menus"), and by default with Liquid Glass unless blur is Off. */
    public static boolean blurMenus(MapleConfig config) {
        if (config == null) return false;
        String blur = get(config, "blur");
        return blur.equals(BLUR_ALL) || (glass(config) && !blur.equals(BLUR_OFF));
    }
    public static boolean glass(MapleConfig config) { return config != null && themeIndex(get(config, "theme")) == GLASS; }

    /**
     * Synchronizes theme and accent color supplied by the Maple Launcher when starting Minecraft.
     * Applies changes whenever the launcher's theme/accent pair changed since the last launch so
     * Launcher Appearance selections flow seamlessly into the in-game Click GUI without clobbering
     * subsequent in-game edits during the same configuration.
     */
    public static void syncFromLauncher(MapleConfig config, String launcherTheme, String launcherAccent) {
        if (config == null) return;
        String normTheme = launcherTheme == null ? "" : launcherTheme.trim().toLowerCase(java.util.Locale.ROOT);
        String mappedTheme = "";
        if (!normTheme.isEmpty()) {
            if ("dark".equals(normTheme)) mappedTheme = "Dark";
            else if ("colorful".equals(normTheme)) mappedTheme = "Colorful";
            else if ("light".equals(normTheme)) mappedTheme = "Light";
            else if ("classic".equals(normTheme)) mappedTheme = "Dark";
            else if ("graphite".equals(normTheme)) mappedTheme = "Graphite";
            else if ("midnight".equals(normTheme)) mappedTheme = "Midnight";
            else if ("glass".equals(normTheme) || "liquid_glass".equals(normTheme) || "liquid glass".equals(normTheme)) mappedTheme = "Liquid Glass";
            else if ("default".equals(normTheme) || "maple".equals(normTheme)) mappedTheme = "Default";
            else mappedTheme = "Default";
        }
        String rawAccent = launcherAccent == null ? "" : launcherAccent.trim();
        String mappedAccent = rawAccent.isEmpty() ? "" : ColorValue.hex(ColorValue.parse(rawAccent));
        if (mappedTheme.isEmpty() && mappedAccent.isEmpty()) return;
        String key = mappedTheme + "|" + mappedAccent;
        String lastKey = config.getString("appearance.lastLauncherKey", "");
        if (key.equals(lastKey)) return;
        if (!mappedTheme.isEmpty()) {
            config.put("mod.appearance.theme", mappedTheme);
        }
        if (!mappedAccent.isEmpty()) {
            config.put("mod.appearance.accent", mappedAccent);
        }
        config.put("appearance.lastLauncherKey", key);
        cached = null;
    }
}
