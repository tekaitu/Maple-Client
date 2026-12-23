package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Theme-aware button with elevated Maple hover/press glow, hairline rims, and crisp measured typography. */
public final class MapleButton extends Button {
    public enum Style { SECONDARY, PRIMARY, NAV, ICON, TAB }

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
    public static MapleButton primary(int x, int y, int w, int h, Component text, OnPress action) { return new MapleButton(x, y, w, h, text, action, -1, Style.PRIMARY); }
    public static MapleButton nav(int x, int y, int w, int h, Component text, int iconKind, OnPress action) { return new MapleButton(x, y, w, h, text, action, iconKind, Style.NAV); }
    public static MapleButton tab(int x, int y, int w, int h, Component text, int iconKind, boolean selected, OnPress action) {
        MapleButton b = new MapleButton(x, y, w, h, text, action, iconKind, Style.TAB);
        b.selected = selected;
        b.selectedBlend = selected ? 1f : 0f;
        return b;
    }
    public static MapleButton icon(int x, int y, int size, int iconKind, OnPress action) { return new MapleButton(x, y, size, size, Component.empty(), action, iconKind, Style.ICON); }

    public MapleButton withAlertDot(boolean showDot) { this.alertDot = showDot; return this; }
    public MapleButton mapleTooltip(String tooltip) { this.mapleTooltip = tooltip; return this; }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        MapleTheme t = MapleTheme.current(MapleConfig.get(mc.gameDirectory.toPath()));
        float dt = clock.tick();
        hover = WalksyMotion.approach(hover, isHoveredOrFocused() && active ? 1f : 0f, 18f, dt, false);
        press = WalksyMotion.approach(press, isHovered() && active && mc.mouseHandler.isLeftPressed() ? 1f : 0f, 30f, dt, false);

        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        float radius = Math.min(6f, h / 2f);
        selectedBlend = WalksyMotion.approach(selectedBlend, selected ? 1f : 0f, 16f, dt, false);
        boolean primary = style == Style.PRIMARY;
        int pressTint = t.light ? 0x24000000 : 0x3DFFFFFF;
        int fill = Gfx.mix(Gfx.mix(t.cardSurface, t.cardHoverFill, hover), pressTint, press);
        if (primary) fill = Gfx.mix(Gfx.mix(Gfx.withAlpha(t.accent, 0xF5), t.accentLight, hover * 0.35f), t.accentDark, press);
        else if (style == Style.TAB) fill = Gfx.mix(fill, t.cardHoverFill, selectedBlend);
        if (!active) fill = Gfx.scaleAlpha(t.cardSurface, 0.55f);

        Gfx.fillRound(g, x, y, w, h, radius, fill);
        int edgeHover = Gfx.withAlpha(t.light ? t.accent : t.accentLight, 0x90);
        if (primary && active) {
            Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, Gfx.withAlpha(0xFFFFFFFF, 0x38));
        } else if (!t.glass && active && (style == Style.SECONDARY || style == Style.NAV || style == Style.ICON || style == Style.TAB)) {
            Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, Gfx.mix(t.border, edgeHover, Math.max(hover, selectedBlend * 0.65f)));
        }
        if (t.glass && active && style != Style.TAB) {
            MapleUi.glassSheen(g, x, y, w, h, radius, primary ? 0x28 : 0x10 + Math.round(hover * 8));
            Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, primary ? Gfx.withAlpha(0xFFFFFFFF, 0x50) : t.border);
        }
        if (active && isFocused()) {
            Gfx.strokeRound(g, x + 1, y + 1, w - 2, h - 2, Math.max(1f, radius - 1), 0.5f,
                t.light ? t.accentDark : t.accentLight);
        }
        if (style == Style.TAB && selectedBlend > 0.01f) {
            Gfx.fillRound(g, x + 7, y + h - 2.5f, w - 14, 2f, 1f, Gfx.scaleAlpha(t.accent, selectedBlend));
        }

        Font font = mc.font;
        int onAccent = dev.mapleclient.core.render.Colors.onColor(t.accent);
        int textColor = active ? (primary ? onAccent : t.text) : Gfx.scaleAlpha(t.muted, 0.55f);
        int iconColor = (style == Style.TAB && selected && active) ? (t.light ? t.accent : t.accentLight) : textColor;
        int ty = y + (h - MapleUi.LINE) / 2;
        String label = getMessage().getString();
        int pad = w < 90 ? 6 : 8;
        if (style == Style.ICON || (iconKind >= 0 && label.isEmpty())) {
            int is = Math.min(16, h - 4);
            MapleUi.icon(g, x + (w - is) / 2, y + (h - is) / 2, is, iconKind, iconColor);
        } else if ((style == Style.NAV || style == Style.TAB) && iconKind >= 0) {
            int is = w < 90 ? 12 : Math.min(14, h - 6);
            MapleUi.icon(g, x + pad, y + (h - is) / 2, is, iconKind, iconColor);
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
