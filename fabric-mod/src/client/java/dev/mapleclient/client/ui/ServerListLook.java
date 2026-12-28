package dev.mapleclient.client.ui;

import dev.mapleclient.client.MapleJoinMultiplayerScreen;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.ServersPage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;

/**
 * How the game's server list looks on Maple's page. The rows are still the game's own, but it writes them for a black background. While
 * the list draws, every colour is brought to a readable contrast with the panel, so a server's description keeps its colours in light themes too.
 */
public final class ServerListLook {
    /** The game's colours for a server's name, and for its description where that has no colour of its own. */
    private static final int NAME = -1, PLAIN = 0xFF808080;
    private static final int PADDING = 8, BAR = 6;
    private static boolean writing;

    private ServerListLook() { }

    public static boolean applies() { return Minecraft.getInstance().screen instanceof MapleJoinMultiplayerScreen; }

    public static int rowWidth(int listWidth) { return listWidth - 2 * PADDING - BAR - 4; }
    public static int scrollBarX(int listRight) { return listRight - PADDING / 2 - BAR; }

    public static void begin() { writing = applies(); }
    public static void end() { writing = false; }

    /** Writes a line of the list. Returns false for all other text, which the game writes itself. */
    public static boolean write(GuiGraphics g, Font font, FormattedCharSequence line, int x, int y, int color) {
        if (!writing) return false;
        writing = false;
        try {
            MapleTheme t = Look.CURRENT;
            readable(g, font, line, x, y, color == NAME ? t.text : color == PLAIN ? t.muted : Colors.readable(color, t.panel), t.panel);
        } finally {
            writing = true;
        }
        return true;
    }

    /** Writes text whose own colours were made for a black background. {@code plain} is for the parts without a colour. */
    static void readable(GuiGraphics g, Font font, FormattedCharSequence line, int x, int y, int plain, int panel) {
        FormattedCharSequence readable = sink -> line.accept((index, style, codePoint) -> sink.accept(index, onPanel(style, panel), codePoint));
        g.drawString(font, readable, x, y, plain | 0xFF000000, false);
    }

    private static Style onPanel(Style style, int panel) {
        TextColor color = style.getColor();
        if (color == null) return style.withoutShadow();
        int readable = Colors.readable(0xFF000000 | color.getValue(), panel) & 0xFFFFFF;
        return readable == color.getValue() ? style.withoutShadow() : style.withColor(readable).withoutShadow();
    }

    public static void selection(GuiGraphics g, int x, int y, int w, int h) {
        ServersPage.selection(McCanvas.of(g), x, y, w, h, Look.CURRENT);
    }

    public static void scrollBar(GuiGraphics g, int x, int y, int h) {
        MapleTheme t = Look.CURRENT;
        Gfx.fillRound(g, x + 1, y + 2, BAR - 2, Math.max(4, h - 4), 2, Colors.withAlpha(t.muted, 0x90));
    }
}
