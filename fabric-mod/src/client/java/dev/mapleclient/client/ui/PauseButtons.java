package dev.mapleclient.client.ui;

import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.render.McTextMetrics;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.ui.Buttons;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Minecraft's own buttons in the pause menu, in Maple's look. What they do, and what other mods add, stays as it is. */
public final class PauseButtons {
    private static final Component BACK = Component.translatable("menu.returnToGame");

    private PauseButtons() { }

    public static boolean restyled(Screen screen) {
        return screen instanceof PauseScreen && Appearance.pauseMenu(ClientModContext.INSTANCE.config());
    }

    public static void draw(GuiGraphics g, Button button, float hover) {
        int x = button.getX(), y = button.getY(), w = button.getWidth(), h = button.getHeight();
        var canvas = McCanvas.of(g);
        var ink = Buttons.paint(canvas, x, y, w, h, Math.min(MapleDesignTokens.RADIUS_CONTROL, h * 0.34f),
            BACK.equals(button.getMessage()) ? Buttons.Variant.PRIMARY : Buttons.Variant.SECONDARY,
            new Buttons.State(button.active, button.isFocused(), false, hover, 0f, 0f), Look.CURRENT);
        Buttons.label(canvas, McTextMetrics.INSTANCE, x, y, w, h, button.getMessage().getString(), -1, false, ink);
    }
}
