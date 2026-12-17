package dev.mapleclient.client.ui;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Base for Maple menu screens: original Maple ambient artwork out of a world, or the live world when one is loaded.
 * The backdrop is drawn only in {@link #renderBackground}, which the game calls once per frame.
 */
public abstract class SceneScreen extends Screen {
    protected SceneScreen(Component title) { super(title); }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (Minecraft.getInstance().level == null) MapleAssetTextures.drawBackdrop(g, width, height);
        MapleTheme theme = MapleTheme.current(MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath()));
        McCanvas.of(g).fill(0, 0, width, height, theme.overlay);
    }
}
