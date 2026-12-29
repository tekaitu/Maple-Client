package dev.mapleclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.core.ui.TitleScene;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.IntBuffer;

/** Draws {@link TitleScene} on Minecraft 1.8.9: one draw call per run of quads with the same image. Render thread only. */
public final class LegacyScene {
    private static final class Picture {
        final int width, height;
        final IntBuffer argb;
        Picture(int width, int height, int[] argb) {
            this.width = width;
            this.height = height;
            this.argb = BufferUtils.createIntBuffer(argb.length);
            this.argb.put(argb).flip();
        }
    }

    private static final int[] TEXTURES = new int[TitleScene.IMAGES];

    private static final TitleScene<Picture> SCENE = new TitleScene<Picture>() {
        @Override protected int animate(float width, float height, float seconds, float pointerX, float pointerY) {
            return MapleUiNative.sceneryFrame(width, height, seconds, pointerX, pointerY, frame);
        }

        @Override protected Picture prepare(int width, int height, int[] argb) { return new Picture(width, height, argb); }

        @Override protected void upload(int index, Picture picture) {
            TEXTURES[index] = GL11.glGenTextures();
            GlStateManager.bindTexture(TEXTURES[index]);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, picture.width, picture.height, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, picture.argb);
        }

        @Override protected void delete() {
            for (int i = 0; i < TEXTURES.length; i++) {
                if (TEXTURES[i] != 0) GlStateManager.deleteTexture(TEXTURES[i]);
                TEXTURES[i] = 0;
            }
        }
    };

    private LegacyScene() { }

    /** False while Minecraft's own background still shows behind or instead of the scene. */
    static boolean covers() { return SCENE.opacity() >= 1f; }

    static void draw(int width, int height, int mouseX, int mouseY, boolean animated) {
        int count = SCENE.next(width, height, MinecraftClient.getInstance().width, mouseX, mouseY, animated);
        if (count == 0) return;
        GlStateManager.enableTexture();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        // Vanilla drops fragments below 10% opacity, which would cut the edges of the lights.
        GlStateManager.disableAlphaTest();
        GlStateManager.disableDepthTest();
        GlStateManager.color(1f, 1f, 1f, 1f);
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        int image = -1;
        for (int i = 0; i < count * TitleScene.QUAD; i += TitleScene.QUAD) {
            float[] quads = SCENE.quads;
            if ((int) quads[i] != image) {
                if (image >= 0) Tessellator.getInstance().draw();
                image = (int) quads[i];
                GlStateManager.bindTexture(TEXTURES[image]);
                buffer.begin(GL11.GL_QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            }
            float opacity = quads[i + 1] * SCENE.opacity(), u0 = quads[i + 10], v0 = quads[i + 11], u1 = quads[i + 12], v1 = quads[i + 13];
            buffer.vertex(quads[i + 2], quads[i + 3], 0).texture(u0, v0).color(1f, 1f, 1f, opacity).next();
            buffer.vertex(quads[i + 4], quads[i + 5], 0).texture(u0, v1).color(1f, 1f, 1f, opacity).next();
            buffer.vertex(quads[i + 6], quads[i + 7], 0).texture(u1, v1).color(1f, 1f, 1f, opacity).next();
            buffer.vertex(quads[i + 8], quads[i + 9], 0).texture(u1, v0).color(1f, 1f, 1f, opacity).next();
        }
        Tessellator.getInstance().draw();
        GlStateManager.enableDepthTest();
        GlStateManager.enableAlphaTest();
        GlStateManager.disableBlend();
    }

    /** Frees the images, because a world was opened. */
    public static void release() { SCENE.release(); }
}
