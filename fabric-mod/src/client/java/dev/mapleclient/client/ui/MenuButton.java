package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.anim.Anim;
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
    private boolean alertDot;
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

    public MenuButton withAlertDot(boolean show) {
        this.alertDot = show;
        return this;
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        MapleTheme t = Look.CURRENT;       // accent, border and text follow the chosen theme; the button surfaces stay dark over the bright panorama
        float dt = clock.tick();
        hover = Anim.approach(hover, isHoveredOrFocused() && active ? 1f : 0f, dt, 16f);
        press = Anim.approach(press, isHovered() && active && mc.mouseHandler.isLeftPressed() ? 1f : 0f, dt, 30f);

        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        float radius = Math.min(h * 0.24f, 8f);
        int fill, edge, text, icon;
        switch (kind) {
            case PRIMARY -> {
                fill = Gfx.mix(Gfx.mix(Gfx.withAlpha(t.accent, 0xF5), t.accentLight, hover * 0.45f), t.accentDark, press);
                edge = Gfx.withAlpha(0xFFFFFFFF, hover > 0.05f ? 0x66 : 0x42);
                text = dev.mapleclient.core.render.Colors.onColor(t.accent); icon = text;
            }
            case QUIT -> {
                int qBase = t.light ? (0xFF000000 | (t.panel & 0xFFFFFF)) : (0xFF000000 | (t.panel & 0xFFFFFF));
                fill = Gfx.scaleAlpha(qBase, hover * (t.light ? 0.92f : 0.90f));
                edge = Gfx.scaleAlpha(hover > 0.05f ? Gfx.mix(t.border, t.danger, 0.5f) : t.border, hover);
                text = t.light ? Gfx.mix(0xFFEAE5DC, t.text, hover) : Gfx.mix(0xFFD0D4DC, 0xFFFFFFFF, hover);
                icon = text;
            }
            default -> {
                int shade = 0xFF000000 | (t.panel & 0xFFFFFF);
                int alphaIdle = t.light ? 0xE6 : (t.glass ? 0x8A : 0xB8);
                int alphaHover = t.light ? 0xF5 : (t.glass ? 0xAE : 0xD8);
                int alphaPress = t.light ? 0xFF : 0xEA;
                int baseFill = Gfx.mix(Gfx.mix(Gfx.withAlpha(shade, alphaIdle), Gfx.withAlpha(shade, alphaHover), hover), Gfx.withAlpha(shade, alphaPress), press);
                fill = hover > 0.01f ? Gfx.mix(baseFill, t.accentGlow, hover * 0.25f) : baseFill;
                edge = Gfx.mix(t.border, Gfx.withAlpha(t.light ? t.accent : t.accentLight, 0xC8), hover);
                text = t.text; icon = hover > 0.1f ? (t.light ? t.accent : t.accentLight) : t.text;
            }
        }
        if (!active) { fill = Gfx.scaleAlpha(fill, 0.55f); edge = Gfx.scaleAlpha(edge, 0.55f); text = Gfx.scaleAlpha(text, 0.6f); icon = Gfx.scaleAlpha(icon, 0.6f); }

        if (kind != Kind.QUIT || hover > 0.01f) {
            Gfx.fillRound(g, x, y, w, h, radius, fill);
            if (kind == Kind.LIST && hover > 0.08f && h >= 18) {
                Gfx.fillRound(g, x + 2, y + 4, 2, h - 8, 1, Gfx.scaleAlpha(t.light ? t.accent : t.accentLight, hover));
            }
            if (Look.GLASS && active) {
                MapleUi.glassSheen(g, x, y, w, h, radius, 0x16 + Math.round(hover * 8));
                if ((edge >>> 24) == 0) edge = Gfx.withAlpha(0xFFFFFFFF, 0x38);
            } else if (active && w > 16 && (kind == Kind.LIST || kind == Kind.PRIMARY)) {
                Gfx.hairline(g, x + Math.max(4, Math.round(radius)), y + 1, w - Math.max(8, Math.round(radius) * 2), t.light ? 0x70FFFFFF : 0x1CFFFFFF);
            }
            if ((edge >>> 24) != 0) Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, edge);
        }

        Font font = mc.font;
        if (kind == Kind.SQUARE) {
            int s = Math.max(9, Math.round(h * 0.6f));
            Glyphs.draw(g, glyph, x + (w - s) / 2, y + (h - s) / 2, s, icon);
            if (alertDot) {
                MapleNotificationIndicator.drawDot(g, x + w - 7, y + 2, 5, t);
            }
            return;
        }
        String label = getMessage().getString();
        if (kind == Kind.LIST && glyph >= 0 && h < 26) {                 // compact action: icon only when the label cannot fit
            int need = MapleUi.bodyWidth(font, label) + Math.max(9, Math.round(h * 0.5f)) + Math.max(6, Math.round(h * 0.5f)) * 2 + 4;
            if (need > w) {
                setTooltip(Tooltip.create(getMessage()));
                int s = Math.max(9, Math.round(h * 0.6f));
                Glyphs.draw(g, glyph, x + (w - s) / 2, y + (h - s) / 2, s, icon);
                return;
            }
            setTooltip(null);
        }
        int ty = y + (h - MapleUi.LINE) / 2 + (kind == Kind.PRIMARY ? 1 : 0);
        int gs = Math.max(9, Math.round(h * 0.6f));
        int pad = Math.max(6, Math.round(h * 0.5f));
        int maxText = w - (glyph >= 0 ? pad * 2 + gs + 4 : pad * 2);
        boolean bold = kind == Kind.PRIMARY;
        String fitted = bold ? MapleUi.fit(font, label, maxText, MapleUi::heading) : MapleUi.fitBody(font, label, maxText);
        int cx = x + w / 2;
        if (glyph >= 0) {
            Glyphs.draw(g, glyph, x + pad, y + (h - gs) / 2, gs, icon);
            cx = x + (w + pad + gs) / 2;
        }
        if (bold) MapleUi.centeredHeading(g, font, fitted, cx, ty, text);
        else MapleUi.centered(g, font, fitted, cx, ty, text);
    }
}
