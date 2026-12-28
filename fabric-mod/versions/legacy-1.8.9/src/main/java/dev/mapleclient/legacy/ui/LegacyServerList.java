package dev.mapleclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.ServersPage;
import dev.mapleclient.legacy.mixin.TextRendererAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.multiplayer.LanScanWidget;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget;
import org.lwjgl.opengl.GL11;

/**
 * The game's own server list on Maple's page: the same rows, clicks and scrolling, without the dirt around them, and with every colour
 * readable on the panel of the theme.
 */
public final class LegacyServerList extends MultiplayerServerListWidget {
    private static final int PADDING = 8, BAR = 6;
    /** Of the rows that are being drawn; null at any other time. */
    private static MapleTheme writing;

    private MapleTheme theme;

    LegacyServerList(MultiplayerScreen page, MinecraftClient client) {
        super(page, client, 0, 0, 0, 0, 36);
        setRenderSelection(false);
    }

    void place(Rect r, int screenHeight) {
        updateBounds(r.w(), screenHeight, r.y() + 2, r.bottom() - 2);
        setXPos(r.x());
        capYPosition();
    }

    public static int nameColor(int color) { return writing == null ? color : writing.text & 0xFFFFFF; }
    public static int plainColor(int color) { return writing == null ? color : writing.muted & 0xFFFFFF; }

    @Override public int getRowWidth() { return width - 2 * PADDING - BAR - 4; }
    @Override protected int getScrollbarPosition() { return xStart + width - PADDING / 2 - BAR; }

    void draw(int mouseX, int mouseY, MapleTheme current) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        theme = current;
        capYPosition();
        // A row that is partly scrolled away must not react to the pointer where something else is.
        boolean inside = isMouseInList(mouseY) && mouseX >= xStart && mouseX < xStart + width;
        int pixels = LegacyCanvas.shared().scale();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(xStart * pixels, client.height - yEnd * pixels, width * pixels, Math.max(0, yEnd - yStart) * pixels);
        try {
            write(client, current, () -> renderList(xStart + PADDING + 2, yStart + 4 - (int) scrollAmount, inside ? mouseX : -1000, inside ? mouseY : -1000));
        } finally {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
        drawBar();
    }

    /** Runs something that writes the game's own coloured text, with those colours readable on the panel. */
    static void write(MinecraftClient client, MapleTheme theme, Runnable text) {
        int[] colors = ((TextRendererAccessor) client.textRenderer).maple$colors(), before = colors.clone();
        for (int i = 0; i < 16; i++) colors[i] = Colors.readable(0xFF000000 | before[i], theme.panel) & 0xFFFFFF;
        writing = theme;
        try {
            text.run();
        } finally {
            writing = null;
            System.arraycopy(before, 0, colors, 0, before.length);
        }
    }

    @Override protected void renderEntry(int index, int x, int y, int rowHeight, int mouseX, int mouseY) {
        if (y > yEnd || y + rowHeight < yStart) return;
        if (isEntrySelected(index)) {
            LegacyCanvas canvas = LegacyCanvas.shared();
            canvas.begin(0, 0, null);
            ServersPage.selection(canvas, x - 2, y - 2, getRowWidth(), rowHeight + 4, theme);
            canvas.end();
        }
        // The game centres this row on the screen, not on the list.
        int shift = getEntry(index) instanceof LanScanWidget ? xStart + width / 2 - client.currentScreen.width / 2 : 0;
        GlStateManager.pushMatrix();
        GlStateManager.translate(shift, 0, 0);
        super.renderEntry(index, x, y, rowHeight, mouseX, mouseY);
        GlStateManager.popMatrix();
    }

    private void drawBar() {
        int max = getMaxScroll(), length = yEnd - yStart;
        if (max <= 0) return;
        // The game drags the bar by the same numbers.
        int bar = Math.max(32, Math.min(length - 8, length * length / getMaxPosition()));
        int top = Math.max(yStart, (int) scrollAmount * (length - bar) / max + yStart);
        LegacyCanvas canvas = LegacyCanvas.shared();
        canvas.begin(0, 0, null);
        Shapes.fillRound(canvas, getScrollbarPosition() + 1, top + 2, BAR - 2, Math.max(4, bar - 4), 2, Colors.withAlpha(theme.muted, 0x90));
        canvas.end();
    }
}
