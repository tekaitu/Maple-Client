package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.Buttons;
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
        Buttons.State with(float hover, float press, float selection) {
            return new Buttons.State(enabled, focused, selected, hover, pressed ? 1f : press, selection);
        }
    }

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

    /** Draws a button without its content; {@link Buttons} says how it looks. */
    public static Buttons.Ink button(GuiGraphics g, int x, int y, int w, int h, float radius, Buttons.Variant variant,
                                     State state, float hover, float press, float selection, MapleTheme t) {
        return Buttons.paint(McCanvas.of(g), x, y, w, h, radius, variant, state.with(hover, press, selection), t);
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
