package dev.mapleclient.client;

import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.Motion;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.MapleComponentKit;
import dev.mapleclient.client.ui.WalksyMotion;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.theme.MapleDesignTokens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Warm, scene-compatible title actions with a distinct play priority. */
final class SceneTitleButton extends Button {
    private final int glyph;
    private final boolean primary;
    private boolean centered;
    private final Anim.Clock clock = new Anim.Clock();
    private float hover, press;
    private String tooltip;

    private SceneTitleButton(int x, int y, int w, int h, String label, int glyph, OnPress action) {
        super(x, y, w, h, Component.literal(label), action, DEFAULT_NARRATION);
        this.glyph = glyph;
        this.primary = "Singleplayer".equals(label);
    }

    static SceneTitleButton list(int x, int y, int w, int h, String label, int glyph, OnPress action) {
        return new SceneTitleButton(x, y, w, h, label, glyph, action);
    }

    /** For the column in the middle. The buttons at the sides start at the left. */
    SceneTitleButton centered(boolean value) { centered = value; return this; }

    SceneTitleButton mapleTooltip(String text) { tooltip = text; return this; }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hot = active && isHoveredOrFocused();
        float dt = clock.tick();
        hover = WalksyMotion.approach(hover, hot ? 1f : 0f, 14f, dt, Motion.off());
        press = WalksyMotion.approach(press, hot && net.minecraft.client.Minecraft.getInstance().mouseHandler.isLeftPressed() ? 1f : 0f, 22f, dt, Motion.off());
        float radius = Math.min(MapleDesignTokens.RADIUS_CONTROL, h * 0.34f);
        MapleComponentKit.Ink ink = MapleComponentKit.button(g, x, y, w, h, radius,
            primary ? MapleComponentKit.ButtonVariant.PRIMARY : MapleComponentKit.ButtonVariant.SECONDARY,
            new MapleComponentKit.State(active, isHovered(), isFocused(), press > 0.1f, false), hover, press, 0f, Look.CURRENT);
        var font = net.minecraft.client.Minecraft.getInstance().font;
        float textScale = h >= 38 ? 1.35f : 1f;
        int size = Math.max(9, Math.min(h >= 38 ? 17 : 13, h - 5));
        String label = MapleUi.fitBody(font, getMessage().getString(), Math.max(12, (int) ((w - size - 20) / textScale)));
        int labelWidth = Math.round(MapleUi.bodyWidth(font, label) * textScale);
        int contentX = centered ? x + (w - size - 6 - labelWidth) / 2 : x + 7;
        Glyphs.draw(g, glyph, contentX, y + (h - size) / 2, size, ink.icon());
        g.pose().pushMatrix();
        g.pose().translate(contentX + size + 6, y + (h - MapleUi.LINE * textScale) / 2f);
        g.pose().scale(textScale, textScale);
        MapleUi.text(g, font, label, 0, 0, ink.text(), false);
        g.pose().popMatrix();
        if (isHovered() && tooltip != null) MapleTooltip.track(this, tooltip, mouseX, mouseY);
    }
}
