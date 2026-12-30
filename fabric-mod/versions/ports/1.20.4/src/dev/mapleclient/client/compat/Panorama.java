package dev.mapleclient.client.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.PanoramaRenderer;
import net.minecraft.resources.ResourceLocation;

/** The game's own turning landscape. Up to 1.20.4 only its title screen draws it. */
public final class Panorama {
    private static final ResourceLocation SHADE = new ResourceLocation("textures/gui/title/background/panorama_overlay.png");
    private static PanoramaRenderer landscape;

    private Panorama() { }

    public static void draw(GuiGraphics g, int width, int height, float delta) {
        if (landscape == null) landscape = new PanoramaRenderer(TitleScreen.CUBE_MAP);
        landscape.render(delta, 1);
        RenderSystem.enableBlend();
        g.blit(SHADE, 0, 0, width, height, 0, 0, 16, 128, 16, 128);
    }
}
