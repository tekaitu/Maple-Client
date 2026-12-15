package dev.mapleclient.core.theme;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.render.Colors;

/**
 * The unified Maple look: deep matte graphite surfaces over the game, warm white text, whisper-thin hairline
 * borders, and {@link Brand} ember orange (#E25303) for active controls and primary actions. Values are packed ARGB.
 */
public final class MapleTheme {
    public static final MapleTheme DARK = new MapleTheme(
        0x58000000, 0xFF14161A, 0x1AFFFFFF, 0x18FFFFFF, Brand.MAIN, Brand.LIGHT, Brand.DARK,
        0xFFFFFFFF, 0xFFB0B5BE, 0xFF2FA86E, 0x26FFFFFF, 0x48000000, 0x22FFFFFF, 0xF4181A1F);

    public final int overlay, panel, surface, border, accent, cyan, accentDark, text, muted, good, surfaceHover, field, fieldHover, popup;
    public final int accentLight;
    /** Elevated Maple tokens for headers, module/setting cards, and active accent glow. */
    public final int headerFill, cardFill, cardHover, accentGlow;
    /** Surface elevation, rail, divider, badge, and status indicator tokens. */
    public final int railBg, cardSelected, elevatedBorder, divider, accentMuted, badgeBg;
    /** Crisp Feather-inspired matte card & semantic button tokens. */
    public final int cardSurface, cardHoverFill, subtleSurface, goodBg, goodBorder, dangerBg, dangerText, dangerBorder;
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
        int opaquePanel = panel | 0xFF000000;
        int hdrAlpha = Math.min(255, panelAlpha + (glass ? 22 : 12));
        int hdrTint = light ? 0xFFEAE5DC : 0xFF0B0C0F;
        this.headerFill = Colors.withAlpha(Colors.mix(opaquePanel, hdrTint, light ? 0.36f : 0.30f), hdrAlpha);
        this.cardFill = surface;
        this.cardHover = surfaceHover;
        this.accentGlow = Colors.withAlpha(accent, light ? 0x24 : 0x36);
        this.railBg = Colors.withAlpha(Colors.mix(opaquePanel, light ? 0xFFE8E2D7 : 0xFF0B0C0F, 0.30f),
            Math.max(182, Math.min(246, glass ? panelAlpha + 26 : panelAlpha)));
        this.cardSelected = Colors.mix(surfaceHover, accent, light ? 0.16f : 0.22f);
        this.elevatedBorder = light ? Colors.withAlpha(0xFF44372B, 0x34) : Colors.withAlpha(0xFFFFFFFF, glass ? 0x42 : 0x1F);
        this.divider = light ? 0x2244372B : 0x16FFFFFF;
        this.accentMuted = Colors.withAlpha(accent, light ? 0x22 : 0x30);
        this.badgeBg = Colors.withAlpha(accent, light ? 0x1E : 0x28);

        int cardTint = light ? 0xFFFFFFFF : 0xFF202329;
        this.cardSurface = glass
            ? Colors.withAlpha(Colors.mix(opaquePanel, cardTint, 0.16f), 0x8E)
            : Colors.withAlpha(Colors.mix(opaquePanel, cardTint, light ? 0.42f : 0.35f), light ? 0xF2 : 0xEA);
        this.cardHoverFill = glass
            ? Colors.withAlpha(Colors.mix(opaquePanel, cardTint, 0.28f), 0xAA)
            : Colors.withAlpha(Colors.mix(opaquePanel, cardTint, light ? 0.65f : 0.60f), light ? 0xFA : 0xF5);
        this.subtleSurface = light ? 0x142D2822 : 0x14FFFFFF;
        this.goodBg = light ? 0xFF1F7A4D : 0xFF1E5631;
        this.goodBorder = Colors.withAlpha(good, light ? 0x70 : 0x80);
        this.dangerBg = light ? 0x22C83C32 : 0x427F1D1D;
        this.dangerText = light ? 0xFFB91C1C : 0xFFEF6B6B;
        this.dangerBorder = light ? 0x50C83C32 : 0x58EF4444;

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
