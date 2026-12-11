package dev.cirrus.core.theme;

import dev.cirrus.core.config.CirrusConfig;
import dev.cirrus.core.render.Colors;

/**
 * The unified Maple look: dark graphite surfaces over the game, warm white text, hairline borders at low contrast, and
 * {@link Brand} ember orange (#E25303) for active controls, indicators, and primary actions. Values are packed ARGB.
 * <p>
 * {@link #DARK} is the default Maple look. {@link #current} resolves the player's Appearance choices ({@link Appearance})
 * cheaply so theme, accent, text colour, and opacity apply immediately.
 */
public final class CirrusTheme {
    public static final CirrusTheme DARK = new CirrusTheme(0x4D000000, 0xFF14161A, 0x1AFFFFFF, 0x1FFFFFFF, Brand.MAIN, Brand.LIGHT, Brand.DARK, 0xFFFFFFFF, 0xFFB9BDC4, 0xFF35D49A,
        0x2BFFFFFF, 0x40000000, 0x26FFFFFF, 0xF2181A1F);

    public final int overlay, panel, surface, border, accent, cyan, accentDark, text, muted, good, surfaceHover, field, fieldHover, popup;
    public final int accentLight;
    /** Elevated Maple tokens for headers, module/setting cards, and active accent glow. */
    public final int headerFill, cardFill, cardHover, accentGlow;
    /** True for the Glass theme: surfaces get a soft top sheen and a brighter rim, and menus blur the game behind them. */
    public final boolean glass;

    public CirrusTheme(int overlay, int panel, int surface, int border, int accent, int accentLight, int accentDark, int text, int muted, int good,
                int surfaceHover, int field, int fieldHover, int popup) {
        this(overlay, panel, surface, border, accent, accentLight, accentDark, text, muted, good, surfaceHover, field, fieldHover, popup, false);
    }

    public CirrusTheme(int overlay, int panel, int surface, int border, int accent, int accentLight, int accentDark, int text, int muted, int good,
                int surfaceHover, int field, int fieldHover, int popup, boolean glass) {
        this.glass = glass;
        this.overlay = overlay; this.panel = panel; this.surface = surface; this.border = border;
        this.accent = accent; this.accentLight = accentLight; this.cyan = accentLight; this.accentDark = accentDark;
        this.text = text; this.muted = muted; this.good = good;
        this.surfaceHover = surfaceHover; this.field = field; this.fieldHover = fieldHover; this.popup = popup;
        int panelAlpha = (panel >>> 24) & 0xFF;
        int hdrAlpha = Math.min(255, panelAlpha + (glass ? 22 : 14));
        this.headerFill = Colors.withAlpha(Colors.mix(panel | 0xFF000000, 0xFF0A0B0E, 0.28f), hdrAlpha);
        this.cardFill = surface;
        this.cardHover = surfaceHover;
        this.accentGlow = Colors.withAlpha(accent, 0x38);
    }

    public static CirrusTheme current(CirrusConfig config) { return Appearance.theme(config); }
}
