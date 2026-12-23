package dev.mapleclient.client.ui;

import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * Main-menu button family: unboxed matte list buttons (centered icon + label, subtle hover lift),
 * solid ember primary button, subtle dark-red Quit Game button, and crisp square utility tiles.
 */
public final class MenuButton extends Button {
    public enum Kind { LIST, PRIMARY, QUIT, SQUARE }

    private final Kind kind;
    private final int glyph;
    private float hover, press;
    private boolean alertDot;
    private String mapleTooltip;
    private final Anim.Clock clock = new Anim.Clock();

    private MenuButton(int x, int y, int w, int h, Component label, int glyph, Kind kind, OnPress action) {
        super(x, y, w, h, label, action, DEFAULT_NARRATION);
        this.glyph = glyph;
        this.kind = kind;
    }

    public static MenuButton list(int x, int y, int w, int h, String label, int glyph, OnPress action) { return new MenuButton(x, y, w, h, Component.literal(label), glyph, Kind.LIST, action); }
    public static MenuButton action(int x, int y, int w, int h, String label, int glyph, OnPress action) { return new MenuButton(x, y, w, h, Component.literal(label), glyph, Kind.LIST, action); }
    public static MenuButton primary(int x, int y, int w, int h, String label, int glyph, OnPress action) { return new MenuButton(x, y, w, h, Component.literal(label), glyph, Kind.PRIMARY, action); }
    public static MenuButton quit(int x, int y, int w, int h, String label, OnPress action) { return new MenuButton(x, y, w, h, Component.literal(label), -1, Kind.QUIT, action); }
    public static MenuButton quit(int x, int y, int w, int h, String label, int glyph, OnPress action) { return new MenuButton(x, y, w, h, Component.literal(label), glyph, Kind.QUIT, action); }
    public static MenuButton square(int x, int y, int size, int glyph, String tooltip, OnPress action) {
        MenuButton b = new MenuButton(x, y, size, size, Component.literal(tooltip), glyph, Kind.SQUARE, action);
        b.mapleTooltip = tooltip;
        return b;
    }

    public MenuButton mapleTooltip(String tooltip) {
        this.mapleTooltip = tooltip;
        return this;
    }

    public MenuButton withAlertDot(boolean show) {
        this.alertDot = show;
        return this;
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        MapleTheme t = Look.CURRENT;
        float dt = clock.tick();
        hover = WalksyMotion.approach(hover, isHoveredOrFocused() && active ? 1f : 0f, 18f, dt, false);
        press = WalksyMotion.approach(press, isHovered() && active && mc.mouseHandler.isLeftPressed() ? 1f : 0f, 30f, dt, false);

        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        float radius = Math.min(h * 0.24f, 6.5f);
        int fill, edge, text, icon;
        switch (kind) {
            case PRIMARY -> {
                fill = Gfx.mix(Gfx.mix(Gfx.withAlpha(t.accent, 0xFA), t.accentLight, hover * 0.35f), t.accentDark, press);
                edge = Gfx.withAlpha(0xFFFFFFFF, hover > 0.05f ? 0x52 : 0x2C);
                text = dev.mapleclient.core.render.Colors.onColor(t.accent);
                icon = text;
            }
            case QUIT -> {
                fill = Gfx.mix(Gfx.mix(t.dangerBg, Gfx.withAlpha(t.danger, 0x8C), hover), Gfx.withAlpha(t.danger, 0xB0), press);
                edge = Gfx.mix(t.dangerBorder, t.danger, hover);
                text = Gfx.mix(t.dangerText, 0xFFFFFFFF, hover * 0.85f);
                icon = text;
            }
            default -> {
                int shade = t.light ? (0xFF000000 | (t.panel & 0xFFFFFF)) : 0xFF171A1F;
                int alphaIdle = t.light ? 0xE6 : (t.glass ? 0x86 : 0xCC);
                int alphaHover = t.light ? 0xF5 : (t.glass ? 0xAA : 0xE6);
                int baseIdle = Gfx.withAlpha(shade, alphaIdle);
                int baseHover = Gfx.withAlpha(t.light ? shade : 0xFF20242C, alphaHover);
                fill = Gfx.mix(Gfx.mix(baseIdle, baseHover, hover), Gfx.withAlpha(shade, 0xF5), press);
                edge = Gfx.mix(t.border, t.elevatedBorder, hover);
                text = t.text;
                icon = hover > 0.1f ? t.text : t.muted;
            }
        }
        if (!active) {
            fill = Gfx.scaleAlpha(fill, 0.55f);
            edge = Gfx.scaleAlpha(edge, 0.55f);
            text = Gfx.scaleAlpha(text, 0.6f);
            icon = Gfx.scaleAlpha(icon, 0.6f);
        }

        Gfx.fillRound(g, x, y, w, h, radius, fill);
        if (Look.GLASS && active) {
            MapleUi.glassSheen(g, x, y, w, h, radius, 0x14 + Math.round(hover * 8));
        }
        if ((edge >>> 24) != 0) {
            Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, edge);
        }

        Font font = mc.font;
        if (kind == Kind.SQUARE) {
            int s = Math.max(9, Math.round(h * 0.54f));
            Glyphs.draw(g, glyph, x + (w - s) / 2, y + (h - s) / 2, s, icon);
            if (alertDot) {
                MapleNotificationIndicator.drawDot(g, x + w - 7, y + 2, 5, t);
            }
            if (isHovered() && mapleTooltip != null && !mapleTooltip.isBlank()) {
                MapleTooltip.track(this, mapleTooltip, mouseX, mouseY);
            }
            return;
        }
        if (kind == Kind.QUIT && w < 72 && glyph >= 0) {
            // Keep the small corner action legible instead of squeezing "Quit" down to an ellipsis.
            int s = Math.max(9, Math.min(16, h - 4));
            Glyphs.draw(g, glyph, x + (w - s) / 2, y + (h - s) / 2, s, icon);
            if (isHovered() && mapleTooltip != null && !mapleTooltip.isBlank()) {
                MapleTooltip.track(this, mapleTooltip, mouseX, mouseY);
            }
            return;
        }
        String label = getMessage().getString();
        String hoverTip = mapleTooltip;
        if (kind == Kind.LIST && glyph >= 0 && h < 24) {
            int need = MapleUi.bodyWidth(font, label) + Math.max(9, Math.round(h * 0.5f)) + Math.max(6, Math.round(h * 0.5f)) * 2 + 4;
            if (need > w) {
                if (isHovered()) MapleTooltip.track(this, label, mouseX, mouseY);
                int s = Math.max(9, Math.round(h * 0.56f));
                Glyphs.draw(g, glyph, x + (w - s) / 2, y + (h - s) / 2, s, icon);
                return;
            }
        }
        int ty = y + (h - MapleUi.LINE) / 2 + (kind == Kind.PRIMARY || kind == Kind.QUIT ? 1 : 0);
        int gs = Math.max(9, Math.round(h * 0.52f));
        int pad = Math.max(8, Math.round(h * 0.48f));
        int maxText = w - (glyph >= 0 ? pad * 2 + gs + 6 : pad * 2);
        boolean bold = kind == Kind.PRIMARY || kind == Kind.QUIT;
        String fitted = bold ? MapleUi.fit(font, label, maxText, MapleUi::heading) : MapleUi.fitBody(font, label, maxText);

        // Center the icon and label together inside list and primary buttons.
        int textW = bold ? MapleUi.headingWidth(font, fitted) : MapleUi.bodyWidth(font, fitted);
        int contentW = (glyph >= 0 ? gs + 6 : 0) + textW;
        int startX = x + Math.max(pad, (w - contentW) / 2);
        if (glyph >= 0) {
            Glyphs.draw(g, glyph, startX, y + (h - gs) / 2, gs, icon);
            startX += gs + 6;
        }
        if (bold) MapleUi.headingText(g, font, fitted, startX, ty, text);
        else MapleUi.text(g, font, fitted, startX, ty, text, false);
        if (isHovered() && hoverTip != null && !hoverTip.isBlank()) {
            MapleTooltip.track(this, hoverTip, mouseX, mouseY);
        }
    }
}
