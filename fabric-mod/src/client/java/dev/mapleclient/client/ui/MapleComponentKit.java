package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.theme.MapleDesignTokens;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Rendering vocabulary shared by Maple's in-game controls. The individual widgets own their input and value state;
 * this class owns their common geometry, surface hierarchy, and interaction-state paint rules.
 *
 * <p>Components use Minecraft's GuiGraphics backend through {@link Gfx}. Keeping this layer renderer-local means
 * screens can reuse the same button, field, selection, and control behavior without leaking Minecraft into Core.</p>
 */
public final class MapleComponentKit {
    public enum Surface { PANEL, RAIL, POPUP, CARD, INSET, HUD }
    public enum ButtonVariant { PRIMARY, SECONDARY, QUIET, ICON, TAB, NAV, DANGER, HAIRLINE, OVERLAY }

    /** Minecraft GUI units. These follow the compact control proportions used by OneConfig's Compose kit. */
    public static final int ICON_FRAME = 32;
    public static final int ICON_GLYPH = 16;
    public static final int SWITCH_WIDTH = 18;
    public static final int SWITCH_HEIGHT = 10;
    public static final int MENU_ROW_HEIGHT = 18;
    public static final int FIELD_HEIGHT = 16;
    public static final int TRACK_HEIGHT = 2;
    public static final float THUMB_RADIUS = 3.5f;

    /** A stable snapshot of a widget's semantic and pointer state for one render pass. */
    public record State(boolean enabled, boolean hovered, boolean focused, boolean pressed, boolean selected) {
        public static State idle() { return new State(true, false, false, false, false); }
        public static State unavailable() { return new State(false, false, false, false, false); }
    }

    /** Foreground colors returned by button painting so labels and glyphs stay in contrast with their surface. */
    public record Ink(int text, int icon) { }

    private MapleComponentKit() { }

    public static void surface(GuiGraphics g, Surface kind, int x, int y, int w, int h, float radius, MapleTheme t) {
        if (w <= 0 || h <= 0) return;
        switch (kind) {
            case PANEL -> {
                Gfx.fillRound(g, x, y, w, h, radius, t.panel);
                if (t.glass) MapleUi.glassSheen(g, x, y, w, h, radius, 0x14);
                Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, t.border);
            }
            case RAIL -> {
                Gfx.fillRound(g, x, y, w, h, radius, t.railBg);
                if (t.glass) MapleUi.glassSheen(g, x, y, w, h, radius, 0x14);
                Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, t.elevatedBorder);
            }
            case POPUP -> {
                // One restrained offset layer matches the reference popup elevation without a stacked shadow pass.
                Gfx.fillRound(g, x, y + 1, w, h, radius, t.light ? 0x18000000 : 0x28000000);
                Gfx.fillRound(g, x, y, w, h, radius, t.popup);
                if (t.glass) MapleUi.glassSheen(g, x, y, w, h, radius, 0x10);
                Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, t.elevatedBorder);
            }
            case CARD -> {
                Gfx.fillRound(g, x, y, w, h, radius, t.cardSurface);
                Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, t.border);
            }
            case INSET -> {
                Gfx.fillRound(g, x, y, w, h, radius, Look.FIELD);
                Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, t.border);
            }
            case HUD -> Gfx.fillRound(g, x, y, w, h, radius,
                t.light ? t.panel : Gfx.mix(t.panel, 0xFF000000, 0.15f));
        }
    }

    /** Paints shared button chrome and returns the correctly contrasted text/icon inks. */
    public static Ink button(GuiGraphics g, int x, int y, int w, int h, float radius, ButtonVariant variant,
                             State state, float hover, float press, float selection, MapleTheme t) {
        if (w <= 0 || h <= 0) return new Ink(t.muted, t.muted);
        boolean active = state.enabled();
        float hovered = active ? clamp(hover) : 0f;
        float pressed = active ? Math.max(clamp(press), state.pressed() ? 1f : 0f) : 0f;
        float selected = active && state.selected() ? clamp(selection) : 0f;
        int fill;
        int border;
        switch (variant) {
            case PRIMARY -> {
                fill = Gfx.mix(Gfx.mix(Gfx.withAlpha(t.accent, 0xF5), t.accentLight, hovered * 0.35f), t.accentDark, pressed);
                border = Gfx.withAlpha(0xFFFFFFFF, t.glass ? 0x50 : 0x38);
            }
            case DANGER -> {
                fill = Gfx.mix(Gfx.mix(Gfx.mix(t.dangerBg, t.danger, 0.55f), t.danger, hovered * 0.45f), 0xFF7F1D1D, pressed * 0.22f);
                border = hovered > 0.01f ? t.danger : t.dangerBorder;
            }
            case QUIET -> {
                fill = Gfx.mix(Gfx.scaleAlpha(t.cardSurface, 0.04f), t.cardHoverFill, hovered * 0.82f);
                fill = Gfx.mix(fill, t.cardSelected, selected * 0.72f);
                border = selected > 0.01f ? Gfx.withAlpha(t.accent, 0x86) : Gfx.scaleAlpha(t.border, hovered * 0.85f);
            }
            case TAB -> {
                fill = Gfx.mix(Gfx.mix(t.cardSurface, t.cardHoverFill, hovered), t.cardSelected, selected);
                border = Gfx.mix(t.border, Gfx.withAlpha(t.light ? t.accent : t.accentLight, 0x90), Math.max(hovered, selected * 0.7f));
            }
            case NAV -> {
                fill = Gfx.mix(0x00FFFFFF, selected > 0.01f ? t.cardHover : t.cardFill, Math.max(hovered, selected * 0.85f));
                border = selected > 0.01f ? Gfx.scaleAlpha(Gfx.withAlpha(t.accent, 0x80), selected)
                    : Gfx.scaleAlpha(t.border, hovered);
            }
            case ICON -> {
                // OneConfig's default icon treatment is Ghost: the glyph carries the control until hover/selection.
                fill = Gfx.mix(0x00000000, Gfx.scaleAlpha(t.cardHoverFill, 0.42f), hovered);
                fill = Gfx.mix(fill, Gfx.scaleAlpha(t.cardSelected, 0.76f), selected);
                border = selected > 0.01f ? Gfx.withAlpha(t.accent, 0x86) : Gfx.scaleAlpha(t.border, hovered * 0.7f);
            }
            case SECONDARY -> {
                fill = Gfx.mix(Gfx.mix(t.cardSurface, t.cardHoverFill, hovered), t.cardHoverFill, pressed * 0.55f);
                fill = Gfx.mix(fill, t.cardSelected, selected);
                border = Gfx.mix(t.border, Gfx.withAlpha(t.light ? t.accent : t.accentLight, 0x90), Math.max(hovered, selected * 0.7f));
            }
            case HAIRLINE -> {
                fill = Gfx.mix(0x00000000, Gfx.scaleAlpha(t.cardHoverFill, 0.62f), hovered);
                fill = Gfx.mix(fill, Gfx.scaleAlpha(t.cardSelected, 0.68f), selected);
                border = Gfx.scaleAlpha(t.elevatedBorder, hovered);
                if (selected > 0.01f) border = Gfx.mix(border, Gfx.withAlpha(t.accent, 0xA0), selected);
            }
            case OVERLAY -> {
                fill = Gfx.mix(Gfx.scaleAlpha(t.cardSurface, 0.62f), Gfx.scaleAlpha(t.cardHoverFill, 0.92f), hovered);
                fill = Gfx.mix(fill, Gfx.scaleAlpha(t.cardSelected, 0.92f), selected);
                border = Gfx.scaleAlpha(t.elevatedBorder, hovered * 0.9f);
            }
            default -> throw new IllegalStateException("Unhandled button variant " + variant);
        }
        if (!active) {
            fill = variant == ButtonVariant.ICON || variant == ButtonVariant.HAIRLINE
                ? 0x00000000 : Gfx.scaleAlpha(t.cardSurface, 0.55f);
            border = variant == ButtonVariant.ICON || variant == ButtonVariant.HAIRLINE ? 0x00000000 : Gfx.scaleAlpha(t.border, 0.62f);
        }
        Gfx.fillRound(g, x, y, w, h, radius, fill);
        if (active && t.glass && variant != ButtonVariant.TAB && variant != ButtonVariant.QUIET) {
            MapleUi.glassSheen(g, x, y, w, h, radius, variant == ButtonVariant.PRIMARY ? 0x28 : 0x10 + Math.round(hovered * 8));
        }
        if ((variant != ButtonVariant.QUIET && variant != ButtonVariant.ICON && variant != ButtonVariant.HAIRLINE && variant != ButtonVariant.OVERLAY)
            || hovered > 0.01f || selected > 0.01f || state.focused()) {
            Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, border);
        }
        if (active && state.focused()) {
            Gfx.strokeRound(g, x + 1, y + 1, Math.max(1, w - 2), Math.max(1, h - 2), Math.max(1f, radius - 1),
                0.5f, t.light ? t.accentDark : t.accentLight);
        }
        if ((variant == ButtonVariant.TAB || variant == ButtonVariant.NAV) && selected > 0.01f && w > 14) {
            Gfx.fillRound(g, x + 7, y + h - 2.5f, w - 14, 2f, 1f,
                Gfx.scaleAlpha(variant == ButtonVariant.NAV ? t.accentLight : t.accent, selected));
        }
        int ink = !active ? Gfx.scaleAlpha(t.muted, 0.55f)
            : variant == ButtonVariant.PRIMARY ? t.onAccent
            : variant == ButtonVariant.DANGER && hovered > 0.01f ? 0xFFFFFFFF
            : state.selected() && (variant == ButtonVariant.TAB || variant == ButtonVariant.NAV || variant == ButtonVariant.ICON) ? (t.light ? t.accent : t.accentLight)
            : (variant == ButtonVariant.TAB || variant == ButtonVariant.NAV || variant == ButtonVariant.ICON || variant == ButtonVariant.HAIRLINE) && hovered <= 0.01f ? t.muted
            : t.text;
        int icon = active && (hovered > 0.01f || selected > 0.01f) ? (state.selected() ? (t.light ? t.accent : t.accentLight) : t.text) : ink;
        return new Ink(ink, icon);
    }

    public static void field(GuiGraphics g, int x, int y, int w, int h, float radius, boolean enabled,
                             boolean hovered, boolean focused, MapleTheme t) {
        int fill = enabled ? (hovered || focused ? Look.FIELD_HOVER : Look.FIELD) : Gfx.scaleAlpha(Look.FIELD, 0.55f);
        int accentInk = t.light ? t.accent : t.accentLight;
        int border = focused ? Gfx.withAlpha(accentInk, 0xCC) : hovered && enabled ? Gfx.withAlpha(accentInk, 0x82) : t.border;
        Gfx.fillRound(g, x, y, w, h, radius, fill);
        Gfx.strokeRound(g, x, y, w, h, radius, focused ? 0.8f : 0.5f, border);
    }

    public static void toggle(GuiGraphics g, int x, int y, boolean on, float progress, boolean enabled, MapleTheme t) {
        toggle(g, x, y, on, false, progress, enabled, t);
    }

    /** OneConfig-style switch anatomy with an optional mixed state. The mixed track stays neutral and the thumb centers. */
    public static void toggle(GuiGraphics g, int x, int y, boolean on, boolean mixed, float progress, boolean enabled, MapleTheme t) {
        float p = enabled ? clamp(progress) : on ? 1f : 0f;
        int w = SWITCH_WIDTH, h = SWITCH_HEIGHT;
        if (mixed) p = 0.5f;
        int track = Gfx.mix(t.controlTrack, t.accent, mixed ? 0f : p);
        if (!enabled) track = Gfx.mix(track, t.panel, 0.45f);
        Gfx.fillRound(g, x, y, w, h, h / 2f, track);
        int edgeOn = Gfx.withAlpha(t.light ? t.accent : t.accentLight, 0x90);
        Gfx.strokeRound(g, x, y, w, h, h / 2f, 0.5f, Gfx.mix(t.border, edgeOn, mixed ? 0f : p));
        float kx = x + 1.5f + (w - h - 3) * p;
        Gfx.fillRound(g, kx, y + 2.25f, h - 4.5f, h - 4.5f, (h - 4.5f) / 2f, t.light ? 0x26000000 : 0x42000000);
        int knobOff = t.light ? 0xFFFFFFFF : 0xFFD5D8DD;
        int knob = Gfx.mix(knobOff, 0xFFFFFFFF, p);
        if (!enabled) knob = Gfx.scaleAlpha(knob, 0.58f);
        Gfx.fillRound(g, kx, y + 2.25f, h - 4.5f, h - 4.5f, (h - 4.5f) / 2f, knob);
    }

    public static void checkbox(GuiGraphics g, int x, int y, int size, boolean checked, boolean enabled,
                                boolean hovered, boolean focused, MapleTheme t) {
        int accentInk = t.light ? t.accent : t.accentLight;
        int fill = checked ? t.accent : (hovered ? t.cardHoverFill : Look.FIELD);
        int border = checked ? t.accent : focused ? accentInk : t.border;
        if (!enabled) { fill = Gfx.scaleAlpha(fill, 0.56f); border = Gfx.scaleAlpha(border, 0.6f); }
        Gfx.fillRound(g, x, y, size, size, Math.max(2, size * 0.22f), fill);
        Gfx.strokeRound(g, x, y, size, size, Math.max(2, size * 0.22f), 0.6f, border);
        if (checked && size >= 9) {
            int glyph = Math.max(7, Math.round(size * 0.78f));
            Glyphs.draw(g, dev.mapleclient.core.render.Icons.CHECK, x + (size - glyph) / 2, y + (size - glyph) / 2, glyph,
                enabled ? t.onAccent : Gfx.scaleAlpha(t.onAccent, 0.6f));
        }
    }

    public static void slider(GuiGraphics g, int tx, int cy, int tw, double fraction, boolean active,
                              boolean hoveringTrack, MapleTheme t) {
        float f = (float) Math.max(0d, Math.min(1d, fraction));
        Gfx.fillRound(g, tx, cy - 1, tw, TRACK_HEIGHT, 1, active ? Gfx.scaleAlpha(t.border, 0.9f) : Gfx.scaleAlpha(t.border, 0.4f));
        Gfx.fillRound(g, tx, cy - 1, Math.max(2, tw * f), TRACK_HEIGHT, 1, active ? t.accent : Gfx.scaleAlpha(t.accent, 0.4f));
        float kr = hoveringTrack ? 4.2f : THUMB_RADIUS;
        float kcx = tx + tw * f;
        Gfx.fillRound(g, kcx - kr, cy - kr, 2 * kr, 2 * kr, kr,
            active ? 0xFFFFFFFF : Gfx.scaleAlpha(0xFFFFFFFF, 0.4f));
        if (t.light && active) Gfx.strokeRound(g, kcx - kr, cy - kr, 2 * kr, 2 * kr, kr, 0.6f, t.accent);
    }

    public static void selectionRow(GuiGraphics g, int x, int y, int w, int h, boolean selected,
                                    boolean hovered, boolean focused, boolean enabled, MapleTheme t) {
        int fill = selected ? t.cardSelected : hovered ? t.cardHoverFill : t.cardSurface;
        if (!enabled) fill = Gfx.scaleAlpha(fill, 0.55f);
        Gfx.fillRound(g, x, y, w, h, MapleDesignTokens.RADIUS_CARD, fill);
        if (selected) Gfx.strokeRound(g, x, y, w, h, MapleDesignTokens.RADIUS_CARD, focused ? 0.8f : 0.5f, Gfx.withAlpha(t.accent, focused ? 0xC0 : 0x90));
        else if (hovered || focused) Gfx.strokeRound(g, x, y, w, h, MapleDesignTokens.RADIUS_CARD, 0.5f, focused ? t.elevatedBorder : t.border);
    }

    public static int accentInk(MapleTheme t) { return t.light ? t.accent : t.accentLight; }

    private static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }
}
