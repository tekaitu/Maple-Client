package dev.mapleclient.core.theme;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.render.Colors;

/**
 * Website-first Maple palette adapted for Minecraft surfaces. Light is the default, dark uses the Website's
 * warm charcoal and muted ember accent, and Forest remains optional. Values are packed ARGB.
 */
public final class MapleTheme {
    public static final MapleTheme LIGHT = new MapleTheme(
        0x50000000, MapleWebsiteTokens.LIGHT_BACKGROUND_PRIMARY, MapleWebsiteTokens.LIGHT_SURFACE_ELEVATED,
        MapleWebsiteTokens.LIGHT_BORDER_ARGB, MapleWebsiteTokens.LIGHT_ACCENT, MapleWebsiteTokens.LIGHT_ACCENT_BRIGHT,
        MapleWebsiteTokens.LIGHT_ACCENT_DEEP, MapleWebsiteTokens.LIGHT_TEXT_PRIMARY, MapleWebsiteTokens.LIGHT_TEXT_SECONDARY,
        0xFF327251, MapleWebsiteTokens.LIGHT_BACKGROUND_SECONDARY, MapleWebsiteTokens.LIGHT_SURFACE_ELEVATED,
        MapleWebsiteTokens.LIGHT_BACKGROUND_SECONDARY, MapleWebsiteTokens.LIGHT_SURFACE, false, true);

    public static final MapleTheme DARK = new MapleTheme(
        0x58000000, MapleWebsiteTokens.DARK_BACKGROUND_PRIMARY, MapleWebsiteTokens.DARK_SURFACE,
        MapleWebsiteTokens.DARK_BORDER_ARGB, MapleWebsiteTokens.DARK_ACCENT, MapleWebsiteTokens.DARK_ACCENT_BRIGHT,
        MapleWebsiteTokens.DARK_ACCENT_DEEP, MapleWebsiteTokens.DARK_TEXT_PRIMARY, MapleWebsiteTokens.DARK_TEXT_SECONDARY,
        0xFF78B98A, MapleWebsiteTokens.DARK_SURFACE_ELEVATED, MapleWebsiteTokens.DARK_BACKGROUND_SECONDARY,
        MapleWebsiteTokens.DARK_SURFACE_ELEVATED, MapleWebsiteTokens.DARK_SURFACE_ELEVATED);

    public final int overlay, panel, surface, border, accent, cyan, accentDark, text, muted, good, surfaceHover, field, fieldHover, popup;
    public final int accentLight;
    /** Elevated Maple tokens for headers, module/setting cards, and active accent glow. */
    public final int headerFill, cardFill, cardHover, accentGlow;
    /** Surface elevation, rail, divider, badge, and status indicator tokens. */
    public final int railBg, cardSelected, elevatedBorder, divider, accentMuted, badgeBg;
    /** Solid matte card & semantic button tokens (opaque unless Glass or explicitly lowered Menu opacity). */
    public final int cardSurface, cardHoverFill, subtleSurface, goodBg, goodBorder, dangerBg, dangerText, dangerBorder;
    public final int statusOnline, statusAway, statusIdle, statusDnd, statusPlaying, statusOffline;
    /** Secondary text drawn straight on the darkened backdrop instead of on a surface; light in every theme because the backdrop is dark. */
    public final int onBackdrop = MapleWebsiteTokens.DARK_TEXT_SECONDARY;

    /** Semantic control and feedback tokens that adapt to light and dark surfaces. */
    public final int controlTrack, danger, warning, onAccent;
    /** True for the Glass theme: surfaces get layered tint, a soft reflection and a brighter rim over Minecraft's menu blur. */
    public final boolean glass;
    /** True for light themes (warm parchment): inks stay dark and shadows/tracks invert cleanly. */
    public final boolean light;
    /** False when the player turned off "Animations": menus then change at once instead of moving. */
    public final boolean animations;

    public MapleTheme(int overlay, int panel, int surface, int border, int accent, int accentLight, int accentDark, int text, int muted, int good,
                      int surfaceHover, int field, int fieldHover, int popup) {
        this(overlay, panel, surface, border, accent, accentLight, accentDark, text, muted, good, surfaceHover, field, fieldHover, popup, false, false);
    }

    public MapleTheme(int overlay, int panel, int surface, int border, int accent, int accentLight, int accentDark, int text, int muted, int good,
                      int surfaceHover, int field, int fieldHover, int popup, boolean glass) {
        this(overlay, panel, surface, border, accent, accentLight, accentDark, text, muted, good, surfaceHover, field, fieldHover, popup, glass, false);
    }

    public MapleTheme(int overlay, int panel, int surface, int border, int accent, int accentLight, int accentDark, int text, int muted, int good,
                      int surfaceHover, int field, int fieldHover, int popup, boolean glass, boolean light) {
        this(overlay, panel, surface, border, accent, accentLight, accentDark, text, muted, good, surfaceHover, field, fieldHover, popup, glass, light, true);
    }

    public MapleTheme(int overlay, int panel, int surface, int border, int accent, int accentLight, int accentDark, int text, int muted, int good,
                      int surfaceHover, int field, int fieldHover, int popup, boolean glass, boolean light, boolean animations) {
        this.animations = animations;
        this.glass = glass;
        this.light = light;
        this.overlay = overlay; this.panel = panel; this.surface = surface; this.border = border;
        this.accent = accent; this.accentLight = accentLight; this.cyan = accentLight; this.accentDark = accentDark;
        this.text = text; this.muted = muted; this.good = good;
        this.surfaceHover = surfaceHover; this.field = field; this.fieldHover = fieldHover; this.popup = popup;

        int panelAlpha = (panel >>> 24) & 0xFF;
        int opaquePanel = panel | 0xFF000000;
        int hdrAlpha = glass ? Math.min(255, panelAlpha + 26) : panelAlpha;
        int hdrTint = light ? MapleWebsiteTokens.LIGHT_SURFACE_ELEVATED : MapleWebsiteTokens.DARK_BACKGROUND_SECONDARY;
        this.headerFill = glass
            ? Colors.withAlpha(Colors.mix(opaquePanel, hdrTint, 0.42f), hdrAlpha)
            : Colors.withAlpha(hdrTint, hdrAlpha);
        this.cardFill = surface;
        this.cardHover = surfaceHover;
        this.accentGlow = Colors.withAlpha(accent, light ? 0x24 : 0x3A);
        int railAlpha = glass ? Math.max(176, Math.min(242, panelAlpha + 28)) : panelAlpha;
        int railTone = light ? MapleWebsiteTokens.LIGHT_SURFACE_ELEVATED
            : (this.accent == MapleWebsiteTokens.DARK_ACCENT ? MapleWebsiteTokens.DARK_BACKGROUND_SECONDARY : 0xFF101612);
        this.railBg = glass
            ? Colors.withAlpha(Colors.mix(opaquePanel, railTone, 0.30f), railAlpha)
            : Colors.withAlpha(railTone, railAlpha);
        this.cardSelected = Colors.mix(surfaceHover, accent, light ? 0.16f : 0.24f);
        this.elevatedBorder = light ? MapleWebsiteTokens.LIGHT_BORDER_ARGB
            : (!glass && this.accent == MapleWebsiteTokens.DARK_ACCENT ? MapleWebsiteTokens.DARK_BORDER_ARGB
                : Colors.withAlpha(0xFFFFFFFF, glass ? 0x52 : 0x26));
        this.divider = light ? 0x222F3B4C : (glass ? 0x28FFFFFF : 0x1EFFFFFF);
        this.accentMuted = glass ? Colors.withAlpha(accent, light ? 0x22 : 0x34) : Colors.mix(opaquePanel, accent, light ? 0.14f : 0.20f);
        this.badgeBg = glass ? Colors.withAlpha(accent, light ? 0x1E : 0x2B) : Colors.mix(opaquePanel, accent, light ? 0.12f : 0.18f);

        int cardTint = light ? MapleWebsiteTokens.LIGHT_SURFACE : MapleWebsiteTokens.DARK_SURFACE_ELEVATED;
        boolean websitePalette = light || this.accent == MapleWebsiteTokens.DARK_ACCENT;
        this.cardSurface = glass
            ? Colors.withAlpha(Colors.mix(opaquePanel, cardTint, 0.28f), 0xD0)
            : websitePalette ? Colors.withAlpha(surface, panelAlpha)
                : Colors.withAlpha(Colors.mix(opaquePanel, cardTint, 0.54f), panelAlpha);
        this.cardHoverFill = glass
            ? Colors.withAlpha(Colors.mix(opaquePanel, cardTint, 0.38f), 0xE2)
            : websitePalette ? Colors.withAlpha(surfaceHover, panelAlpha)
                : Colors.withAlpha(Colors.mix(opaquePanel, surfaceHover, 0.72f), panelAlpha);
        this.subtleSurface = glass
            ? (light ? 0x282D2822 : 0x26FFFFFF)
            : websitePalette ? Colors.withAlpha(surface, panelAlpha)
                : Colors.withAlpha(Colors.mix(opaquePanel, MapleDesignTokens.MAPLE_GRAPHITE_SURFACE, 0.35f), panelAlpha);
        this.goodBg = light ? 0xFF1F7A4D : 0xFF1E5631;
        this.goodBorder = Colors.withAlpha(good, light ? 0x70 : 0x80);
        this.dangerBg = glass ? (light ? 0x22C83C32 : 0x427F1D1D) : (light ? 0xFFFCE8E6 : 0xFF2D1619);
        this.dangerText = light ? 0xFFB91C1C : 0xFFEF6B6B;
        this.dangerBorder = light ? 0x60C83C32 : 0x78EF4444;

        this.statusOnline = good;
        this.statusAway = light ? 0xFFD97706 : 0xFFF59E0B;
        this.statusIdle = light ? 0xFFCA8A04 : 0xFFFACC15;
        this.statusDnd = light ? 0xFFDC2626 : 0xFFEF4444;
        this.statusPlaying = light ? 0xFF2563EB : 0xFF60A5FA;
        this.statusOffline = light ? 0xFF9E9488 : 0xFF6E7480;
        this.controlTrack = glass ? (light ? 0x382D2822 : 0x26FFFFFF) : (light ? 0x33E25303 : 0xFF302A27);
        this.danger = light ? 0xFFC83C32 : 0xFFEF5350;
        this.warning = light ? 0xFFB87000 : 0xFFF2B64D;
        this.onAccent = Colors.onColor(accent);
    }

    public static MapleTheme current(MapleConfig config) { return Appearance.theme(config); }
}
