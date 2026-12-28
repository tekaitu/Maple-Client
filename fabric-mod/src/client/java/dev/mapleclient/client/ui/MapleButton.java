package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Theme-aware button with elevated Maple hover/press glow, hairline rims, and crisp measured typography. */
public final class MapleButton extends Button {
    public enum Style { SECONDARY, PRIMARY, QUIET, NAV, ICON, TAB, HAIRLINE, OVERLAY }

    private final Style style;
    private final int iconKind;
    private float hover, press, selectedBlend;
    private boolean selected;
    private boolean alertDot;
    private String mapleTooltip;
    private final Anim.Clock clock = new Anim.Clock();

    private MapleButton(int x, int y, int w, int h, Component text, OnPress action, int iconKind, Style style) {
        super(x, y, w, h, text, action, DEFAULT_NARRATION);
        this.iconKind = iconKind;
        this.style = style;
    }

    public static MapleButton of(int x, int y, int w, int h, Component text, OnPress action) { return new MapleButton(x, y, w, h, text, action, -1, Style.SECONDARY); }
    public static MapleButton quiet(int x, int y, int w, int h, Component text, OnPress action) { return new MapleButton(x, y, w, h, text, action, -1, Style.QUIET); }
    public static MapleButton primary(int x, int y, int w, int h, Component text, OnPress action) { return new MapleButton(x, y, w, h, text, action, -1, Style.PRIMARY); }
    public static MapleButton nav(int x, int y, int w, int h, Component text, int iconKind, OnPress action) { return new MapleButton(x, y, w, h, text, action, iconKind, Style.NAV); }
    public static MapleButton tab(int x, int y, int w, int h, Component text, int iconKind, boolean selected, OnPress action) {
        MapleButton b = new MapleButton(x, y, w, h, text, action, iconKind, Style.TAB);
        b.selected = selected;
        b.selectedBlend = selected ? 1f : 0f;
        return b;
    }
    public static MapleButton hairline(int x, int y, int w, int h, Component text, OnPress action) { return new MapleButton(x, y, w, h, text, action, -1, Style.HAIRLINE); }
    public static MapleButton overlay(int x, int y, int w, int h, Component text, OnPress action) { return new MapleButton(x, y, w, h, text, action, -1, Style.OVERLAY); }
    public static MapleButton icon(int x, int y, int size, int iconKind, OnPress action) { return new MapleButton(x, y, size, size, Component.empty(), action, iconKind, Style.ICON); }

    public MapleButton withAlertDot(boolean showDot) { this.alertDot = showDot; return this; }
    public MapleButton mapleTooltip(String tooltip) { this.mapleTooltip = tooltip; return this; }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        MapleTheme t = MapleTheme.current(MapleConfig.get(mc.gameDirectory.toPath()));
        float dt = clock.tick();
        hover = WalksyMotion.approach(hover, isHoveredOrFocused() && active ? 1f : 0f, 18f, dt, Motion.off());
        press = WalksyMotion.approach(press, isHovered() && active && mc.mouseHandler.isLeftPressed() ? 1f : 0f, 30f, dt, Motion.off());

        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        float radius = Math.min(MapleDesignTokens.RADIUS_CONTROL, h / 2f);
        selectedBlend = WalksyMotion.approach(selectedBlend, selected ? 1f : 0f, 16f, dt, Motion.off());
        MapleComponentKit.ButtonVariant variant = switch (style) {
            case PRIMARY -> MapleComponentKit.ButtonVariant.PRIMARY;
            case SECONDARY -> MapleComponentKit.ButtonVariant.SECONDARY;
            case QUIET -> MapleComponentKit.ButtonVariant.QUIET;
            case NAV -> MapleComponentKit.ButtonVariant.NAV;
            case ICON -> MapleComponentKit.ButtonVariant.ICON;
            case TAB -> MapleComponentKit.ButtonVariant.TAB;
            case HAIRLINE -> MapleComponentKit.ButtonVariant.HAIRLINE;
            case OVERLAY -> MapleComponentKit.ButtonVariant.OVERLAY;
        };
        MapleComponentKit.Ink ink = MapleComponentKit.button(g, x, y, w, h, radius, variant,
            new MapleComponentKit.State(active, isHovered(), isFocused(), press > 0.1f, selected), hover, press, selectedBlend, t);

        Font font = mc.font;
        int textColor = ink.text();
        int iconColor = ink.icon();
        int ty = y + (h - MapleUi.LINE) / 2;
        String label = getMessage().getString();
        int pad = w < 90 ? 6 : 8;
        if (style == Style.ICON || (iconKind >= 0 && label.isEmpty())) {
            int is = Math.min(MapleComponentKit.ICON_GLYPH, Math.round(h * 0.56f));
            Glyphs.draw(g, iconKind, x + (w - is) / 2, y + (h - is) / 2, is, iconColor);
        } else if ((style == Style.NAV || style == Style.TAB) && iconKind >= 0) {
            int is = w < 90 ? 12 : Math.min(14, h - 6);
            Glyphs.draw(g, iconKind, x + pad, y + (h - is) / 2, is, iconColor);
            String fitted = MapleUi.fitBody(font, label, w - pad * 2 - is - 6);
            MapleUi.text(g, font, fitted, x + pad + is + 6, ty, textColor, false);
        } else {
            String fitted = MapleUi.fitBody(font, label, w - pad * 2);
            int tw = MapleUi.bodyWidth(font, fitted);
            MapleUi.text(g, font, fitted, x + (w - tw) / 2, ty, textColor, false);
        }
        if (alertDot) {
            Gfx.fillRound(g, x + w - 8, y + 3, 5, 5, 2.5f, 0xFFEF4444);
        }
        if (isHovered() && mapleTooltip != null && !mapleTooltip.isBlank()) {
            MapleTooltip.track(this, mapleTooltip, mouseX, mouseY);
        }
    }
}
