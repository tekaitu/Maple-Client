package dev.mapleclient.core.theme;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.render.Colors;

/**
 * The unified Maple look: dark graphite surfaces over the game, warm white text, hairline borders at low contrast, and
 * {@link Brand} ember orange (#E25303) for active controls, indicators, and primary actions. Values are packed ARGB.
 * <p>
 * {@link #DARK} is the default Maple look. {@link #current} resolves the player's Appearance choices ({@link Appearance})
 * cheaply so theme, accent, text colour, and opacity apply immediately.
 */
public final class MapleTheme {
    public static final MapleTheme DARK = new MapleTheme(0x4D000000, 0xFF14161A, 0x1AFFFFFF, 0x1FFFFFFF, Brand.MAIN, Brand.LIGHT, Brand.DARK, 0xFFFFFFFF, 0xFFB9BDC4, 0xFF35D49A,
        0x2BFFFFFF, 0x40000000, 0x26FFFFFF, 0xF2181A1F);

    public final int overlay, panel, surface, border, accent, cyan, accentDark, text, muted, good, surfaceHover, field, fieldHover, popup;
    public final int accentLight;
    /** Elevated Maple tokens for headers, module/setting cards, and active accent glow. */
    public final int headerFill, cardFill, cardHover, accentGlow;
    /** Feather-inspired surface elevation, rail, divider, badge, and status indicator tokens. */
    public final int railBg, cardSelected, elevatedBorder, divider, accentMuted, badgeBg;
    public final int statusOnline, statusAway, statusPlaying, statusOffline;
    /** Semantic control and feedback tokens that adapt to light and dark surfaces. */
    public final int controlTrack, danger, warning, onAccent;
    /** True for the Glass theme: surfaces get a soft top sheen and a brighter rim, and menus blur the game behind them. */
    public final boolean glass;
    /** True for light themes (warm parchment): inks stay dark and shadows/tracks invert cleanly. */
    public final boolean light;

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
        this.glass = glass;
        this.light = light;
        this.overlay = overlay; this.panel = panel; this.surface = surface; this.border = border;
        this.accent = accent; this.accentLight = accentLight; this.cyan = accentLight; this.accentDark = accentDark;
        this.text = text; this.muted = muted; this.good = good;
        this.surfaceHover = surfaceHover; this.field = field; this.fieldHover = fieldHover; this.popup = popup;
        int panelAlpha = (panel >>> 24) & 0xFF;
        int hdrAlpha = Math.min(255, panelAlpha + (glass ? 22 : 14));
        int hdrTint = light ? 0xFFEAE5DC : 0xFF0A0B0E;
        this.headerFill = Colors.withAlpha(Colors.mix(panel | 0xFF000000, hdrTint, light ? 0.36f : 0.28f), hdrAlpha);
        this.cardFill = surface;
        this.cardHover = surfaceHover;
        this.accentGlow = Colors.withAlpha(accent, light ? 0x26 : 0x38);
        this.railBg = Colors.withAlpha(Colors.mix(panel | 0xFF000000, light ? 0xFFE8E2D7 : 0xFF090A0D, 0.35f),
            Math.max(168, Math.min(242, glass ? panelAlpha + 26 : panelAlpha)));
        this.cardSelected = Colors.mix(surfaceHover, accent, light ? 0.16f : 0.22f);
        this.elevatedBorder = light ? Colors.withAlpha(0xFF44372B, 0x3D) : Colors.withAlpha(0xFFFFFFFF, glass ? 0x48 : 0x2C);
        this.divider = light ? 0x2644372B : 0x1AFFFFFF;
        this.accentMuted = Colors.withAlpha(accent, light ? 0x24 : 0x33);
        this.badgeBg = Colors.withAlpha(accent, light ? 0x1F : 0x2B);
        this.statusOnline = good;
        this.statusAway = light ? 0xFFD97706 : 0xFFF59E0B;
        this.statusPlaying = light ? 0xFF2563EB : 0xFF60A5FA;
        this.statusOffline = Colors.withAlpha(muted, 0x99);
        this.controlTrack = light ? 0x382D2822 : 0x26FFFFFF;
        this.danger = light ? 0xFFC83C32 : 0xFFEF5350;
        this.warning = light ? 0xFFB87000 : 0xFFF2B64D;
        this.onAccent = Colors.onColor(accent);
    }

    public static MapleTheme current(MapleConfig config) { return Appearance.theme(config); }
}
