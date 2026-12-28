package dev.mapleclient.core.ui;

import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

/** How Maple's buttons look, on every Minecraft version. A version's own widget keeps the input and the animation. */
public final class Buttons {
    private Buttons() { }

    public enum Variant { PRIMARY, SECONDARY, QUIET, ICON, TAB, NAV, DANGER, HAIRLINE, OVERLAY }

    /** What the pointer and the keyboard do with a button right now. The amounts go from 0 to 1. */
    public static final class State {
        public final boolean enabled, focused, selected;
        public final float hover, press, selection;

        public State(boolean enabled, boolean focused, boolean selected, float hover, float press, float selection) {
            this.enabled = enabled;
            this.focused = focused;
            this.selected = selected;
            this.hover = enabled ? clamp(hover) : 0f;
            this.press = enabled ? clamp(press) : 0f;
            this.selection = enabled && selected ? clamp(selection) : 0f;
        }
    }

    /** The colours that stay readable on the button that was just drawn. */
    public static final class Ink {
        private final int text, icon;
        public Ink(int text, int icon) { this.text = text; this.icon = icon; }
        public int text() { return text; }
        public int icon() { return icon; }
    }

    /** Draws the button without its content. */
    public static Ink paint(Canvas c, int x, int y, int w, int h, float radius, Variant variant, State state, MapleTheme t) {
        if (w <= 0 || h <= 0) return new Ink(t.muted, t.muted);
        boolean active = state.enabled;
        float hovered = state.hover, pressed = state.press, selected = state.selection;
        int accentInk = t.light ? t.accent : t.accentLight;
        int fill, border;
        switch (variant) {
            case PRIMARY:
                fill = Colors.mix(Colors.mix(Colors.withAlpha(t.accent, 0xF5), t.accentLight, hovered * 0.35f), t.accentDark, pressed);
                border = Colors.withAlpha(0xFFFFFFFF, t.glass ? 0x50 : 0x38);
                break;
            case DANGER:
                fill = Colors.mix(Colors.mix(Colors.mix(t.dangerBg, t.danger, 0.55f), t.danger, hovered * 0.45f), 0xFF7F1D1D, pressed * 0.22f);
                border = hovered > 0.01f ? t.danger : t.dangerBorder;
                break;
            case QUIET:
                fill = Colors.mix(Colors.scaleAlpha(t.cardSurface, 0.04f), t.cardHoverFill, hovered * 0.82f);
                fill = Colors.mix(fill, t.cardSelected, selected * 0.72f);
                border = selected > 0.01f ? Colors.withAlpha(t.accent, 0x86) : Colors.scaleAlpha(t.border, hovered * 0.85f);
                break;
            case TAB:
                fill = Colors.mix(Colors.mix(t.cardSurface, t.cardHoverFill, hovered), t.cardSelected, selected);
                border = Colors.mix(t.border, Colors.withAlpha(accentInk, 0x90), Math.max(hovered, selected * 0.7f));
                break;
            case NAV:
                fill = Colors.mix(0x00FFFFFF, selected > 0.01f ? t.cardHover : t.cardFill, Math.max(hovered, selected * 0.85f));
                border = selected > 0.01f ? Colors.scaleAlpha(Colors.withAlpha(t.accent, 0x80), selected)
                    : Colors.scaleAlpha(t.border, hovered);
                break;
            case ICON:
                // Only the icon shows until the pointer is on it or it is selected.
                fill = Colors.mix(0x00000000, Colors.scaleAlpha(t.cardHoverFill, 0.42f), hovered);
                fill = Colors.mix(fill, Colors.scaleAlpha(t.cardSelected, 0.76f), selected);
                border = selected > 0.01f ? Colors.withAlpha(t.accent, 0x86) : Colors.scaleAlpha(t.border, hovered * 0.7f);
                break;
            case SECONDARY:
                fill = Colors.mix(Colors.mix(t.cardSurface, t.cardHoverFill, hovered), t.cardHoverFill, pressed * 0.55f);
                fill = Colors.mix(fill, t.cardSelected, selected);
                border = Colors.mix(t.border, Colors.withAlpha(accentInk, 0x90), Math.max(hovered, selected * 0.7f));
                break;
            case HAIRLINE:
                fill = Colors.mix(0x00000000, Colors.scaleAlpha(t.cardHoverFill, 0.62f), hovered);
                fill = Colors.mix(fill, Colors.scaleAlpha(t.cardSelected, 0.68f), selected);
                border = Colors.scaleAlpha(t.elevatedBorder, hovered);
                if (selected > 0.01f) border = Colors.mix(border, Colors.withAlpha(t.accent, 0xA0), selected);
                break;
            default: // OVERLAY
                fill = Colors.mix(Colors.scaleAlpha(t.cardSurface, 0.62f), Colors.scaleAlpha(t.cardHoverFill, 0.92f), hovered);
                fill = Colors.mix(fill, Colors.scaleAlpha(t.cardSelected, 0.92f), selected);
                border = Colors.scaleAlpha(t.elevatedBorder, hovered * 0.9f);
        }
        boolean bare = variant == Variant.ICON || variant == Variant.HAIRLINE;
        if (!active) {
            fill = bare ? 0x00000000 : Colors.scaleAlpha(t.cardSurface, 0.55f);
            border = bare ? 0x00000000 : Colors.scaleAlpha(t.border, 0.62f);
        }
        Shapes.fillRound(c, x, y, w, h, radius, fill);
        if (active && t.glass && variant != Variant.TAB && variant != Variant.QUIET)
            sheen(c, x, y, w, h, radius, variant == Variant.PRIMARY ? 0x28 : 0x10 + Math.round(hovered * 8));
        if (!bare && variant != Variant.QUIET && variant != Variant.OVERLAY || hovered > 0.01f || selected > 0.01f || state.focused)
            Shapes.strokeRound(c, x, y, w, h, radius, 0.5f, border);
        if (active && state.focused)
            Shapes.strokeRound(c, x + 1, y + 1, Math.max(1, w - 2), Math.max(1, h - 2), Math.max(1f, radius - 1),
                0.5f, t.light ? t.accentDark : t.accentLight);
        if ((variant == Variant.TAB || variant == Variant.NAV) && selected > 0.01f && w > 14)
            Shapes.fillRound(c, x + 7, y + h - 2.5f, w - 14, 2f, 1f,
                Colors.scaleAlpha(variant == Variant.NAV ? t.accentLight : t.accent, selected));
        boolean quietInk = variant == Variant.TAB || variant == Variant.NAV || variant == Variant.ICON;
        int ink = !active ? Colors.scaleAlpha(t.muted, 0.55f)
            : variant == Variant.PRIMARY ? t.onAccent
            : variant == Variant.DANGER && hovered > 0.01f ? 0xFFFFFFFF
            : state.selected && quietInk ? accentInk
            : (quietInk || variant == Variant.HAIRLINE) && hovered <= 0.01f ? t.muted
            : t.text;
        int icon = active && (hovered > 0.01f || selected > 0.01f) ? (state.selected ? accentInk : t.text) : ink;
        return new Ink(ink, icon);
    }

    /** The light along the upper edge of the Liquid Glass theme. */
    public static void sheen(Canvas c, int x, int y, int w, int h, float radius, int strength) {
        if (w < 8 || h < 8) return;
        int inset = Math.max(3, Math.round(radius));
        int reach = Math.min(Math.round(h * 0.25f), 26);
        if (x + inset >= x + w - inset || reach < 3) return;
        c.fill(x + inset, y + 1, x + w - inset, y + 2, Colors.withAlpha(0xFFFFFFFF, Math.min(255, strength * 3)));
        int band = Math.max(1, reach / 3);
        c.fill(x + inset, y + 3, x + w - inset, y + 3 + band, Colors.withAlpha(0xFFFFFFFF, Math.round(strength * 0.42f)));
        c.fill(x + inset + 2, y + 4 + band, x + w - inset - 2, Math.min(y + h - 2, y + 4 + band * 2), Colors.withAlpha(0xFFFFFFFF, Math.round(strength * 0.16f)));
        c.fill(x + w - 2, y + inset, x + w - 1, y + h - inset, Colors.withAlpha(0xFFFFFFFF, Math.round(strength * 0.24f)));
    }

    /** A square with only an icon. */
    public static void tile(Canvas c, int x, int y, int size, int icon, State state, MapleTheme t) {
        Ink ink = paint(c, x, y, size, size, Math.min(size * 0.24f, 6.5f), Variant.ICON, state, t);
        int s = Math.max(9, Math.round(size * 0.54f));
        c.icon(icon, x + (size - s) / 2, y + (size - s) / 2, s, ink.icon());
    }

    /** Icon and label in the middle of a button, or only the icon when {@code icon} is not negative and there is no room for more. */
    public static void label(Canvas c, TextMetrics m, int x, int y, int w, int h, String label, int icon, boolean bold, Ink ink) {
        TextStyle style = bold ? TextStyle.HEADING : TextStyle.BODY;
        int size = Math.max(9, Math.round(h * 0.52f)), pad = icon >= 0 ? Math.max(8, Math.round(h * 0.48f)) : 4;
        int lead = icon >= 0 ? size + 6 : 0;
        String fitted = TextFit.fit(m, label, w - pad * 2 - lead, style);
        int left = x + Math.max(pad, (w - lead - m.width(fitted, style)) / 2);
        if (icon >= 0) c.icon(icon, left, y + (h - size) / 2, size, ink.icon());
        c.text(fitted, style, left + lead, y + (h - TextFit.LINE) / 2 + (bold ? 1 : 0), ink.text(), false);
    }

    private static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }
}
