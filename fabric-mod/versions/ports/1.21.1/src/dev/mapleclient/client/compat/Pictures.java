package dev.mapleclient.client.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

/** Draws pictures in a colour in the interface; {@code GuiGraphics} can do that itself since 1.21.2. Render thread only. */
public final class Pictures {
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
        sprite(g, type, Minecraft.getInstance().getGuiSprites().getSprite(sprite), x, y, width, height, argb);
    }

    public static void sprite(GuiGraphics g, Function<ResourceLocation, RenderType> type, TextureAtlasSprite sprite, int x, int y, int width, int height, int argb) {
        quad(g, type.apply(sprite.atlasLocation()), x, y, width, height, sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1(), argb);
    }

    private static void quad(GuiGraphics g, RenderType type, int x, int y, int width, int height, float u0, float v0, float u1, float v1, int argb) {
        var pose = g.pose().last().pose();
        var out = g.bufferSource().getBuffer(type);
        out.addVertex(pose, x, y, 0).setUv(u0, v0).setColor(argb);
        out.addVertex(pose, x, y + height, 0).setUv(u0, v1).setColor(argb);
        out.addVertex(pose, x + width, y + height, 0).setUv(u1, v1).setColor(argb);
        out.addVertex(pose, x + width, y, 0).setUv(u1, v0).setColor(argb);
        g.flush();
    }
}
