package dev.cirrus.client.ui;

import dev.cirrus.core.theme.CirrusTheme;
import dev.cirrus.core.anim.Anim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/**
 * Main-menu button family: wide list buttons (icon + centred label), the accent-filled primary button, the quiet quit
 * button and square icon tiles. Hover and press are animated; the layout owner decides every rectangle.
 */
public final class MenuButton extends Button {
    public enum Kind { LIST, PRIMARY, QUIT, SQUARE }

    private final Kind kind;
    private final int glyph;
    private float hover, press;
    private final Anim.Clock clock = new Anim.Clock();

    private MenuButton(int x, int y, int w, int h, Component label, int glyph, Kind kind, OnPress action) {
        super(x, y, w, h, label, action, DEFAULT_NARRATION);
        this.glyph = glyph;
        this.kind = kind;
    }

    public static MenuButton list(int x, int y, int w, int h, String label, int glyph, OnPress action) { return new MenuButton(x, y, w, h, Component.literal(label), glyph, Kind.LIST, action); }
    /** Compact icon + label action (footers). Falls back to the icon alone, with a tooltip, when the label does not fit. */
    public static MenuButton action(int x, int y, int w, int h, String label, int glyph, OnPress action) { return new MenuButton(x, y, w, h, Component.literal(label), glyph, Kind.LIST, action); }
    public static MenuButton primary(int x, int y, int w, int h, String label, int glyph, OnPress action) { return new MenuButton(x, y, w, h, Component.literal(label), glyph, Kind.PRIMARY, action); }
    public static MenuButton quit(int x, int y, int w, int h, String label, OnPress action) { return new MenuButton(x, y, w, h, Component.literal(label), -1, Kind.QUIT, action); }
    public static MenuButton square(int x, int y, int size, int glyph, String tooltip, OnPress action) {
        MenuButton b = new MenuButton(x, y, size, size, Component.literal(tooltip), glyph, Kind.SQUARE, action);
        b.setTooltip(Tooltip.create(Component.literal(tooltip)));
        return b;
    }

    /** List and square buttons show the icon in its own colours; the primary (accent-filled) and quiet quit buttons keep a plain tint. */
    private void glyph(GuiGraphics g, int x, int y, int size, int tint) {
        if (kind == Kind.LIST || kind == Kind.SQUARE) Glyphs.drawColor(g, glyph, x, y, size, active ? 255 : 150);
        else Glyphs.draw(g, glyph, x, y, size, tint);
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        CirrusTheme t = Look.CURRENT;       // accent, border and text follow the chosen theme; the button surfaces stay dark over the bright panorama
        float dt = clock.tick();
        hover = Anim.approach(hover, isHoveredOrFocused() && active ? 1f : 0f, dt, 16f);
        press = Anim.approach(press, isHovered() && active && mc.mouseHandler.isLeftPressed() ? 1f : 0f, dt, 30f);

        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        float radius = Math.min(h * 0.24f, 8f);
        int fill, edge, text, icon;
        switch (kind) {
            case PRIMARY -> {
                fill = Gfx.mix(Gfx.mix(Gfx.withAlpha(t.accent, 0xE6), t.accentLight, hover * 0.5f), t.accentDark, press);
                edge = 0;
                text = dev.cirrus.core.render.Colors.onColor(t.accent); icon = text;
            }
            case QUIT -> {
                fill = Gfx.scaleAlpha(0xFF1C1C1C, hover);
                edge = Gfx.scaleAlpha(t.border, hover);
                text = Gfx.mix(t.muted, 0xFFFFFFFF, hover); icon = text;
            }
            default -> {
                int shade = 0xFF000000 | (t.panel & 0xFFFFFF);   // the theme's panel colour: near black for Maple, navy for Midnight
                fill = Gfx.mix(Gfx.mix(Gfx.withAlpha(shade, 0x78), Gfx.withAlpha(shade, 0xA0), hover), Gfx.withAlpha(shade, 0xBE), press);
                edge = 0;
                text = 0xFFFFFFFF; icon = 0xFFFFFFFF;
            }
        }
        if (!active) { fill = Gfx.scaleAlpha(fill, 0.55f); edge = Gfx.scaleAlpha(edge, 0.55f); text = Gfx.scaleAlpha(text, 0.6f); icon = Gfx.scaleAlpha(icon, 0.6f); }

        if (kind != Kind.QUIT || hover > 0.01f) {
            Gfx.fillRound(g, x, y, w, h, radius, fill);
            if (Look.GLASS && active) {
                CirrusUi.glassSheen(g, x, y, w, h, radius, 0x14 + Math.round(hover * 8));
                if ((edge >>> 24) == 0) edge = Gfx.withAlpha(0xFFFFFFFF, 0x38);
            }
            if ((edge >>> 24) != 0) Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, edge);
        }

        Font font = mc.font;
        if (kind == Kind.SQUARE) {
            int s = Math.max(9, Math.round(h * 0.52f));
            glyph(g, x + (w - s) / 2, y + (h - s) / 2, s, icon);
            return;
        }
        String label = getMessage().getString();
        if (kind == Kind.LIST && glyph >= 0 && h < 26) {                 // compact action: icon only when the label cannot fit
            int need = CirrusUi.bodyWidth(font, label) + Math.max(9, Math.round(h * 0.5f)) + Math.max(6, Math.round(h * 0.5f)) * 2 + 4;
            if (need > w) {
                setTooltip(Tooltip.create(getMessage()));
                int s = Math.max(9, Math.round(h * 0.55f));
                glyph(g, x + (w - s) / 2, y + (h - s) / 2, s, icon);
                return;
            }
            setTooltip(null);
        }
        int ty = y + (h - CirrusUi.LINE) / 2 + (kind == Kind.PRIMARY ? 1 : 0);
        int gs = Math.max(9, Math.round(h * 0.5f));
        int pad = Math.max(6, Math.round(h * 0.5f));
        int maxText = w - (glyph >= 0 ? pad * 2 + gs + 4 : pad * 2);
        boolean bold = kind == Kind.PRIMARY;
        String fitted = bold ? CirrusUi.fit(font, label, maxText, CirrusUi::heading) : CirrusUi.fitBody(font, label, maxText);
        int cx = x + w / 2;
        if (glyph >= 0) {
            glyph(g, x + pad, y + (h - gs) / 2, gs, icon);
            cx = x + (w + pad + gs) / 2;
        }
        if (bold) CirrusUi.centeredHeading(g, font, fitted, cx, ty, text);
        else CirrusUi.centered(g, font, fitted, cx, ty, text);
    }
}
