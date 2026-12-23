package dev.mapleclient.client;

import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.WalksyMotion;
import dev.mapleclient.core.anim.Anim;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Warm, scene-compatible title actions with a distinct play priority. */
final class SceneTitleButton extends Button {
    private final int glyph;
    private final boolean primary;
    private final boolean playAction;
    private final Anim.Clock clock = new Anim.Clock();
    private float hover, press;
    private String tooltip;

    private SceneTitleButton(int x, int y, int w, int h, String label, int glyph, OnPress action) {
        super(x, y, w, h, Component.literal(label), action, DEFAULT_NARRATION);
        this.glyph = glyph;
        this.primary = "Singleplayer".equals(label);
        this.playAction = primary || "Multiplayer".equals(label) || "Settings".equals(label) || "Mods".equals(label);
    }

    static SceneTitleButton list(int x, int y, int w, int h, String label, int glyph, OnPress action) {
        return new SceneTitleButton(x, y, w, h, label, glyph, action);
    }

    SceneTitleButton mapleTooltip(String text) { tooltip = text; return this; }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hot = active && isHoveredOrFocused();
        float dt = clock.tick();
        hover = WalksyMotion.approach(hover, hot ? 1f : 0f, 14f, dt, false);
        press = WalksyMotion.approach(press, hot && net.minecraft.client.Minecraft.getInstance().mouseHandler.isLeftPressed() ? 1f : 0f, 22f, dt, false);
        int fill = Gfx.mix(primary ? 0xFFE25303 : 0xEE222426, primary ? 0xFFFF843D : 0xFF36393B, hover);
        fill = Gfx.mix(fill, 0xFF33251B, press * 0.35f);
        int edge = Gfx.mix(primary ? 0xFFEF7535 : 0xFF505355, 0xFFFFA164, hover);
        int ink = primary ? 0xFF302014 : 0xFFF2E9DC;
        if (!active) ink = 0xFF9A8975;
        float radius = Math.min(6f, h * 0.25f);
        Gfx.fillRound(g, x, y, w, h, radius, fill);
        Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, edge);
        if (isFocused()) Gfx.strokeRound(g, x + 1, y + 1, w - 2, h - 2, radius - 1, 0.5f, 0xFFFFD2A2);
        var font = net.minecraft.client.Minecraft.getInstance().font;
        float textScale = h >= 38 ? 1.35f : 1f;
        int size = Math.max(9, Math.min(h >= 38 ? 17 : 13, h - 5));
        String label = MapleUi.fitBody(font, getMessage().getString(), Math.max(12, (int) ((w - size - 20) / textScale)));
        int labelWidth = Math.round(MapleUi.bodyWidth(font, label) * textScale);
        int contentX = playAction ? x + (w - size - 6 - labelWidth) / 2 : x + 7;
        Glyphs.draw(g, glyph, contentX, y + (h - size) / 2, size, ink);
        g.pose().pushMatrix();
        g.pose().translate(contentX + size + 6, y + (h - MapleUi.LINE * textScale) / 2f);
        g.pose().scale(textScale, textScale);
        MapleUi.text(g, font, label, 0, 0, ink, false);
        g.pose().popMatrix();
        if (isHovered() && tooltip != null) MapleTooltip.track(this, tooltip, mouseX, mouseY);
    }
}
