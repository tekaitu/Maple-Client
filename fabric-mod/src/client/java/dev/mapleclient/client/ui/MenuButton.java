package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.render.McTextMetrics;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.Buttons;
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
        hover = WalksyMotion.approach(hover, isHoveredOrFocused() && active ? 1f : 0f, 18f, dt, Motion.off());
        press = WalksyMotion.approach(press, isHovered() && active && mc.mouseHandler.isLeftPressed() ? 1f : 0f, 30f, dt, Motion.off());

        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        Buttons.State state = new Buttons.State(active, isFocused(), false, hover, press, 0f);
        Canvas canvas = McCanvas.of(g);
        if (kind == Kind.SQUARE) {
            Buttons.tile(canvas, x, y, w, glyph, state, t);
            if (alertDot) {
                MapleNotificationIndicator.drawDot(g, x + w - 7, y + 2, 5, t);
            }
            if (isHovered() && mapleTooltip != null && !mapleTooltip.isBlank()) {
                MapleTooltip.track(this, mapleTooltip, mouseX, mouseY);
            }
            return;
        }
        Buttons.Ink ink = Buttons.paint(canvas, x, y, w, h, Math.min(h * 0.24f, 6.5f), switch (kind) {
            case PRIMARY -> Buttons.Variant.PRIMARY;
            case QUIT -> Buttons.Variant.DANGER;
            default -> Buttons.Variant.SECONDARY;
        }, state, t);
        int icon = ink.icon();
        Font font = mc.font;
        if (kind == Kind.QUIT && w < 50 && glyph >= 0) {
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
        Buttons.label(canvas, McTextMetrics.INSTANCE, x, y, w, h, label, glyph, kind == Kind.PRIMARY, ink);
        if (isHovered() && hoverTip != null && !hoverTip.isBlank()) {
            MapleTooltip.track(this, hoverTip, mouseX, mouseY);
        }
    }
}
