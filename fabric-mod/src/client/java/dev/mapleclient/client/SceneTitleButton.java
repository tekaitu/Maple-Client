package dev.mapleclient.client;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.render.McTextMetrics;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.Motion;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.WalksyMotion;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.ui.Buttons;
import dev.mapleclient.core.ui.TitleArt;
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
        TitleArt.button(McCanvas.of(g), McTextMetrics.INSTANCE, x, y, w, h, getMessage().getString(), glyph, primary, centered,
            new Buttons.State(active, isFocused(), false, hover, press, 0f), Look.CURRENT);
        if (isHovered() && tooltip != null) MapleTooltip.track(this, tooltip, mouseX, mouseY);
    }
}
