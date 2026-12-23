package dev.mapleclient.client;

import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.MapleUi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Warm, scene-compatible title actions with a distinct play priority. */
final class SceneTitleButton extends Button {
    private final int glyph;
    private final boolean primary;

    private SceneTitleButton(int x, int y, int w, int h, String label, int glyph, OnPress action) {
        super(x, y, w, h, Component.literal(label), action, DEFAULT_NARRATION);
        this.glyph = glyph;
        this.primary = "Singleplayer".equals(label);
    }

    static SceneTitleButton list(int x, int y, int w, int h, String label, int glyph, OnPress action) {
        return new SceneTitleButton(x, y, w, h, label, glyph, action);
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hot = active && isHoveredOrFocused();
        int fill = primary ? (hot ? 0xFFFF843D : 0xFFE25303) : (hot ? 0xFFE0C39B : 0xFFEAD7B8);
        if (hot && net.minecraft.client.Minecraft.getInstance().mouseHandler.isLeftPressed()) fill = primary ? 0xFFC84902 : 0xFFD4B58B;
        int edge = hot ? 0xFF9B410B : 0xFFC5AB84;
        int ink = active ? 0xFF39291C : 0xFF806F5C;
        Gfx.fillRound(g, x, y, w, h, 3, fill);
        Gfx.strokeRound(g, x, y, w, h, 3, 0.5f, edge);
        if (isFocused()) Gfx.strokeRound(g, x + 1, y + 1, w - 2, h - 2, 2, 0.5f, 0xFF57320F);
        var font = net.minecraft.client.Minecraft.getInstance().font;
        int size = Math.max(9, Math.min(13, h - 5));
        Glyphs.draw(g, glyph, x + 7, y + (h - size) / 2, size, ink);
        String label = MapleUi.fitBody(font, getMessage().getString(), Math.max(12, w - size - 20));
        MapleUi.text(g, font, label, x + size + 13, y + (h - MapleUi.LINE) / 2, ink, false);
    }
}