package dev.mapleclient.core.theme;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AppearanceTest {
    private static MapleConfig config() {
        try { return MapleConfig.get(java.nio.file.Files.createTempDirectory("maple-appearance")); } catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }
    private static Setting setting(String key) { return ModSettings.find(Appearance.settings(), key); }
    private static void set(MapleConfig c, String key, String value) { ModSettings.set(c, Appearance.ID, setting(key), value); }

    @Test void theNametagLeafIsNotAnAppearanceOption() {
        for (Setting s : Appearance.settings()) {
            assertFalse(s.key().equals("nametagicon") || s.key().equals("ownnametag"), "nametag options live in the Nametag module: " + s.key());
        }
    }

    @Test void maplesTitleScreenIsOnUntilThePlayerSwitchesItOff() {
        MapleConfig c = config();
        assertTrue(Appearance.titleScreen(c));
        set(c, "titlescreen", "false");
        assertFalse(Appearance.titleScreen(c));
    }

    @Test void maplesPauseMenuIsOnUntilThePlayerSwitchesItOff() {
        MapleConfig c = config();
        assertTrue(Appearance.pauseMenu(c));
        set(c, "pausemenu", "false");
        assertFalse(Appearance.pauseMenu(c));
        assertTrue(Appearance.titleScreen(c), "the title screen has its own switch");
    }

    @Test void defaultsMatchTheMapleWebsiteLightPalette() {
        MapleTheme t = Appearance.theme(config());
        assertEquals(MapleWebsiteTokens.LIGHT_BACKGROUND_PRIMARY, t.panel, "the Website light canvas is the product default");
        MapleTheme d = MapleTheme.LIGHT;
        assertEquals(d.accent, t.accent);
        assertEquals(d.accentLight, t.accentLight);
        assertEquals(d.accentDark, t.accentDark);
        assertEquals(d.text, t.text);
        assertEquals(d.muted, t.muted);
        assertEquals(d.panel, t.panel);
        // Appearance derives the popup alpha (0xFF opaque for non-glass) and the overlay from the Screen dim setting (30% = 0x4D);
        assertEquals(d.popup & 0xFFFFFF, t.popup & 0xFFFFFF);
        assertEquals(0xFF, t.popup >>> 24);
        assertEquals(0x4D000000, t.overlay);
        assertEquals(d.surface, t.surface);
        assertFalse(Appearance.minecraftFont(config()));
        assertTrue(Appearance.blurHudEditor(config()), "the HUD editor blurs the game by default");
        assertFalse(Appearance.blurMenus(config()));
    }

    @Test void theMapleAccentLeadsOnGraphiteAndForestRemainsOptional() {
        MapleConfig c = config();
        MapleTheme maple = Appearance.theme(c);
        assertEquals(Brand.MAIN, maple.accent);
        assertEquals(0xFFE25303, maple.accent);
        assertNotEquals(MapleDesignTokens.MAPLE_FOREST, maple.panel);
        set(c, "theme", "Colorful");
        assertEquals(0xFF142019 & 0xFFFFFF, Appearance.theme(c).panel & 0xFFFFFF);
    }

    @Test void textIsReadableInEveryTheme() {
        MapleConfig c = config();
        for (String theme : Appearance.THEMES) for (String text : Appearance.TEXTS) {
            set(c, "theme", theme);
            set(c, "textcolor", text);
            MapleTheme t = Appearance.theme(c);
            assertTrue(contrast(t.text, t.panel) >= 4.5, theme + "/" + text + " text " + contrast(t.text, t.panel));
            assertTrue(contrast(t.muted, t.panel) >= 4.5, theme + "/" + text + " muted text " + contrast(t.muted, t.panel));
        }
    }

    /** WCAG contrast ratio of two colours, ignoring transparency. */
    private static double contrast(int a, int b) {
        double la = relativeLuminance(a), lb = relativeLuminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double relativeLuminance(int argb) {
        double sum = 0;
        double[] weight = {0.2126, 0.7152, 0.0722};
        for (int i = 0; i < 3; i++) {
            double v = (argb >> (16 - 8 * i) & 0xFF) / 255.0;
            sum += weight[i] * (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
        return sum;
    }

    @Test void solidMapleThemesLeadTheAppearanceSelector() {
        assertArrayEquals(new String[] {"Default", "Dark", "Colorful", "Light"}, Appearance.PRIMARY_THEMES);
        assertTrue(java.util.Arrays.asList(Appearance.THEMES).contains("Liquid Glass"),
            "the optional glass theme stays available to existing users");
    }

    @Test void anOldNamedAccentKeepsItsColour() {
        MapleConfig c = config();
        set(c, "accent", "Ocean");
        assertEquals(0xFF2E8BE6, Appearance.theme(c).accent);
    }

    @Test void anyHexAccentIsUsedAsIs() {
        MapleConfig c = config();
        set(c, "accent", "#12AB9F");
        assertEquals(0xFF12AB9F, Appearance.theme(c).accent);
    }

    @Test void accentChoiceChangesTheHighlightColours() {
        MapleConfig c = config();
        set(c, "accent", "#2E8BE6");
        MapleTheme t = Appearance.theme(c);
        assertNotEquals(Brand.MAIN, t.accent);
        assertEquals(0xFF2E8BE6, t.accent);
        assertNotEquals(t.accent, t.accentLight);
        assertNotEquals(t.accent, t.accentDark);
        set(c, "accent", "#E25303");
        assertEquals(Brand.MAIN, Appearance.theme(c).accent);
    }

    @Test void menusAreSolidByDefault() {
        MapleTheme t = Appearance.theme(config());
        assertEquals(255, t.panel >>> 24, "menu panels are opaque unless the player lowers Menu opacity");
        assertEquals(255, MapleTheme.DARK.panel >>> 24);
    }

    @Test void menuOpacityScalesThePanelAlphaOnly() {
        MapleConfig c = config();
        set(c, "menuopacity", "100");
        MapleTheme solid = Appearance.theme(c);
        set(c, "menuopacity", "40");
        MapleTheme airy = Appearance.theme(c);
        assertEquals(255, solid.panel >>> 24);
        assertEquals(Math.round(255 * 0.4f), airy.panel >>> 24);
        assertEquals(solid.panel & 0xFFFFFF, airy.panel & 0xFFFFFF);
        assertEquals(solid.popup, airy.popup, "popups stay near-opaque so their text is always readable");
    }

    @Test void screenDimSetsTheOverlayAlpha() {
        MapleConfig c = config();
        set(c, "dim", "0");
        assertEquals(0, Appearance.theme(c).overlay >>> 24);
        set(c, "dim", "60");
        assertEquals(Math.round(255 * 0.6f), Appearance.theme(c).overlay >>> 24);
    }

    @Test void themesChangeTheSurfacesAndMaintainReadableContrast() {
        MapleConfig c = config();
        int maple = Appearance.theme(c).panel;
        for (String name : Appearance.THEMES) {
            set(c, "theme", name);
            MapleTheme t = Appearance.theme(c);
            int rgb = t.panel & 0xFFFFFF;
            int luma = (((rgb >> 16) & 0xFF) * 3 + ((rgb >> 8) & 0xFF) * 6 + (rgb & 0xFF)) / 10;
            if (t.light) {
                assertTrue(luma > 200, name + " light theme must stay bright");
                assertTrue(dev.mapleclient.core.render.Colors.luminance(t.text) < 0.25f, name + " light theme must use dark ink");
            } else {
                assertTrue(luma < 70, name + " must stay dark for light text");
                assertTrue(dev.mapleclient.core.render.Colors.luminance(t.text) > 0.7f, name + " dark theme must use light ink");
            }
        }
        set(c, "theme", "Midnight");
        assertNotEquals(maple & 0xFFFFFF, Appearance.theme(c).panel & 0xFFFFFF);
    }

    @Test void launcherSyncMapsDarkColorfulAndLightThemes() {
        MapleConfig c = config();
        Appearance.syncFromLauncher(c, "light", "#E55416");
        MapleTheme light = Appearance.theme(c);
        assertTrue(light.light);
        assertEquals(0xFFE55416, light.accent);
        Appearance.syncFromLauncher(c, "colorful", "#FF641F");
        MapleTheme colorful = Appearance.theme(c);
        assertFalse(colorful.light);
        assertEquals(0xFFFF641F, colorful.accent);
        assertEquals(0x142019, colorful.panel & 0xFFFFFF);
        Appearance.syncFromLauncher(c, "dark", "#FF641F");
        MapleTheme dark = Appearance.theme(c);
        assertFalse(dark.light);
        assertEquals(MapleWebsiteTokens.DARK_BACKGROUND_PRIMARY & 0xFFFFFF, dark.panel & 0xFFFFFF);
        Appearance.syncFromLauncher(c, "classic", "#FF641F");
        MapleTheme classic = Appearance.theme(c);
        assertEquals(MapleTheme.DARK.panel & 0xFFFFFF, classic.panel & 0xFFFFFF);
        assertEquals(0xFFFF641F, classic.accent);
        Appearance.syncFromLauncher(c, "glass", "#2E8BE6");
        assertTrue(Appearance.theme(c).glass);
        Appearance.syncFromLauncher(c, "midnight", "#2E8BE6");
        assertEquals(0x10172B, Appearance.theme(c).panel & 0xFFFFFF);
    }

    @Test void emptyLauncherSyncLeavesInGameAppearanceUntouched() {
        MapleConfig c = config();
        set(c, "theme", "Midnight");
        set(c, "accent", "#12AB9F");
        Appearance.syncFromLauncher(c, null, null);
        Appearance.syncFromLauncher(c, "  ", "");
        assertEquals(0x10172B, Appearance.theme(c).panel & 0xFFFFFF);
        assertEquals(0xFF12AB9F, Appearance.theme(c).accent);
        assertEquals("", c.getString("appearance.lastLauncherKey", ""));
    }

    @Test void textColourAndFontAndBlurAreReadable() {
        MapleConfig c = config();
        set(c, "textcolor", "Warm");
        assertEquals(0xFF2D2822, Appearance.theme(c).text);
        set(c, "font", "Minecraft");
        assertTrue(Appearance.minecraftFont(c));
        set(c, "blur", "All menus");
        assertTrue(Appearance.blurMenus(c));
        assertTrue(Appearance.blurHudEditor(c));
        set(c, "blur", "Off");
        assertFalse(Appearance.blurHudEditor(c));
    }

    @Test void unknownStoredValuesFallBackToDefaults() {
        MapleConfig c = config();
        c.put(ModSettings.configKey(Appearance.ID, "accent"), "Hotpink");
        c.put(ModSettings.configKey(Appearance.ID, "menuopacity"), "9999");
        MapleTheme t = Appearance.theme(c);
        assertEquals(Brand.MAIN, t.accent);
        assertTrue((t.panel >>> 24) <= 255);
    }

    @Test void glassIsAirierBrighterRimmedAndBlursMenus() {
        MapleConfig c = config();
        set(c, "theme", "Graphite");
        MapleTheme graphite = Appearance.theme(c);
        assertFalse(graphite.glass);
        assertFalse(Appearance.blurMenus(c), "only Glass blurs menus on its own");
        set(c, "theme", "Glass");
        MapleTheme glass = Appearance.theme(c);
        assertTrue(glass.glass && Appearance.glass(c));
        assertTrue((glass.panel >>> 24) < (graphite.panel >>> 24), "more of the game shows through");
        assertTrue((glass.border >>> 24) > (graphite.border >>> 24), "a visible rim");
        assertTrue(Appearance.blurMenus(c), "Glass blurs behind menus by default");
        set(c, "blur", "Off");
        assertFalse(Appearance.blurMenus(c), "blur Off wins");
        set(c, "blur", "All menus");
        set(c, "theme", "Maple");
        assertTrue(Appearance.blurMenus(c));
    }

    @Test void menuOpacityCanGoDownToFifteenPercent() {
        MapleConfig c = config();
        set(c, "menuopacity", "5");
        assertEquals(Math.round(255 * 0.15f), Appearance.theme(c).panel >>> 24);
    }

    @Test void resetRestoresTheDefaultLook() {
        MapleConfig c = config();
        set(c, "accent", "Rose");
        set(c, "theme", "Glass");
        ModSettings.reset(c, Appearance.ID, Appearance.settings());
        assertEquals(MapleTheme.LIGHT.accent, Appearance.theme(c).accent);
        assertEquals(MapleTheme.LIGHT.panel, Appearance.theme(c).panel);
    }

    @Test void liquidGlassAndPrimaryCardsAndAliasesWorkCleanly() {
        MapleConfig c = config();
        set(c, "theme", "Liquid Glass");
        assertTrue(Appearance.glass(c) && Appearance.theme(c).glass);
        assertEquals("Liquid Glass", Appearance.currentThemeName(c));

        set(c, "theme", "Maple");
        assertEquals("Default", Appearance.currentThemeName(c));
        assertEquals(MapleTheme.LIGHT.panel, Appearance.theme(c).panel);

        Appearance.syncFromLauncher(c, "liquid_glass", "#7C3AED");
        assertTrue(Appearance.theme(c).glass);
        assertEquals(0xFF7C3AED, Appearance.theme(c).accent);

        assertEquals(4, Appearance.PRIMARY_THEMES.length);
        assertEquals(6, Appearance.ACCENT_PRESETS.length);
    }
}
