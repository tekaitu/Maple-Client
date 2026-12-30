package dev.mapleclient.client.compat;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

/** Draws pictures in a colour in the interface; {@code GuiGraphics} can do that itself since 1.21.2. Render thread only. */
public final class Pictures {
    private static final ResourceLocation ICONS = new ResourceLocation("textures/gui/icons.png");

    private Pictures() { }

    public static void blit(GuiGraphics g, ResourceLocation picture, int x, int y, float u, float v, int width, int height, int pictureWidth, int pictureHeight) {
        blit(g, picture, x, y, u, v, width, height, width, height, pictureWidth, pictureHeight, -1);
    }

    /** @param partWidth how much of the picture is stretched into {@code width}, in its own pixels */
    public static void blit(GuiGraphics g, ResourceLocation picture, int x, int y, float u, float v, int width, int height, int partWidth, int partHeight,
                            int pictureWidth, int pictureHeight, int argb) {
        quad(g, GuiTypes.textured(picture), x, y, width, height, u / pictureWidth, v / pictureHeight, (u + partWidth) / pictureWidth, (v + partHeight) / pictureHeight, argb);
    }

    public static void sprite(GuiGraphics g, Function<ResourceLocation, RenderType> type, ResourceLocation sprite, int x, int y, int width, int height, int argb) {
        // The crosshair is the only one that Maple asks for; the game's pictures were together on a few sheets before 1.20.2.
        if (!sprite.getPath().equals("hud/crosshair")) throw new IllegalArgumentException("No such picture on this release: " + sprite);
        quad(g, type.apply(ICONS), x, y, width, height, 0, 0, 15 / 256f, 15 / 256f, argb);
    }

    public static void sprite(GuiGraphics g, Function<ResourceLocation, RenderType> type, TextureAtlasSprite sprite, int x, int y, int width, int height, int argb) {
        quad(g, type.apply(sprite.atlasLocation()), x, y, width, height, sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1(), argb);
    }

    private static void quad(GuiGraphics g, RenderType type, int x, int y, int width, int height, float u0, float v0, float u1, float v1, int argb) {
        var pose = g.pose().last().pose();
        var out = g.bufferSource().getBuffer(type);
        out.vertex(pose,x, y, 0).uv(u0, v0).color(argb).endVertex();
        out.vertex(pose,x, y + height, 0).uv(u0, v1).color(argb).endVertex();
        out.vertex(pose,x + width, y + height, 0).uv(u1, v1).color(argb).endVertex();
        out.vertex(pose,x + width, y, 0).uv(u1, v0).color(argb).endVertex();
        g.flush();
    }
}
