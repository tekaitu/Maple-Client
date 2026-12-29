package dev.mapleclient.client.render;

import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import net.minecraft.client.Minecraft;

/** {@link TextMetrics} for Minecraft 1.21.11, measuring with the game's font renderer and the Maple Inter font styles. */
public final class McTextMetrics implements TextMetrics {
    public static final McTextMetrics INSTANCE = new McTextMetrics();
    private McTextMetrics() { }

    @Override public int width(String text, TextStyle style) {
        var font = Minecraft.getInstance().font;
        switch (style) {
            case SMALL: return MapleUi.smallWidth(font, text);
            case HEADING: return MapleUi.headingWidth(font, text);
            case HUD: return MapleUi.GAME.width(font, text);
            default: return MapleUi.bodyWidth(font, text);
        }
    }

    @Override public int lineHeight(TextStyle style) { return TextFit.LINE; }
}
