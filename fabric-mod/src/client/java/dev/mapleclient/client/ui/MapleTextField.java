package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Unified rounded Maple text field container & EditBox factory. */
public final class MapleTextField {
    private MapleTextField() { }

    public static EditBox create(Font font, int x, int y, int w, int h, String narration, String hint, int maxLength) {
        EditBox box = new EditBox(font, x, y, Math.max(20, w), Math.max(10, h), Component.literal(narration));
        box.setBordered(false);
        box.setTextShadow(false);
        box.setMaxLength(maxLength);
        if (hint != null && !hint.isEmpty()) {
            box.setHint(MapleUi.small(hint));
        }
        return box;
    }

    public static void drawChrome(GuiGraphics g, int x, int y, int w, int h, float radius, boolean focused, MapleTheme t) {
        int accentInk = t.light ? t.accent : t.accentLight;
        Gfx.fillRound(g, x, y, w, h, radius, Look.FIELD);
        Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, focused ? Gfx.withAlpha(accentInk, 0xCC) : t.border);
    }
}
