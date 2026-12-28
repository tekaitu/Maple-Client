package dev.mapleclient.client.ui;

import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.theme.MapleDesignTokens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A navigation destination with a label and supporting description. */
public final class MapleActionCard extends Button {
    private final int icon;
    private final String description;
    private final boolean featured;
    private final Anim.Clock clock = new Anim.Clock();
    private float hover;

    public MapleActionCard(int x, int y, int w, int h, int icon, String title,
                           String description, boolean featured, OnPress action) {
        super(x, y, w, h, Component.literal(title), action, DEFAULT_NARRATION);
        this.icon = icon;
        this.description = description;
        this.featured = featured;
    }

    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        MapleTheme t = Look.CURRENT;
        hover = Motion.approach(hover, isHoveredOrFocused() && active ? 1 : 0, clock.tick(), 18);
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        int accent = t.light ? t.accent : t.accentLight;
        MapleComponentKit.selectionRow(g, x, y, w, h, featured, hover > 0.01f, isFocused(), active, t);
        if (featured) Gfx.strokeRound(g, x, y, w, h, MapleDesignTokens.RADIUS_CARD, 0.6f, accent);
        int iconSize = Math.min(28, h - 12), ix = x + 8, iy = y + (h - iconSize) / 2;
        Gfx.fillRound(g, ix, iy, iconSize, iconSize, MapleDesignTokens.RADIUS_CONTROL, featured ? Gfx.withAlpha(t.accent, 0x35) : t.subtleSurface);
        int glyph = Math.min(15, iconSize - 6);
        Glyphs.draw(g, icon, ix + (iconSize - glyph) / 2, iy + (iconSize - glyph) / 2, glyph, featured || hover > 0.1f ? accent : t.muted);
        var font = Minecraft.getInstance().font;
        int tx = ix + iconSize + 8, available = Math.max(10, x + w - tx - 10);
        int ty = y + (h - 23) / 2;
        MapleUi.text(g, font, MapleUi.fitBody(font, getMessage().getString(), available), tx, ty, active ? t.text : t.muted, false);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, description, available), tx, ty + 12, t.muted, false);
    }
}
