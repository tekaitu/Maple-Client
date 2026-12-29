package dev.mapleclient.client.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.core.ui.TitleScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix3x2f;

import java.util.Arrays;

/** Draws {@link TitleScene} on Minecraft 1.21.11: one GUI element per run of quads with the same image. Render thread only. */
public final class SceneRenderer {
    private static final GpuImage[] TEXTURES = new GpuImage[TitleScene.IMAGES];

    private static final TitleScene<NativeImage> SCENE = new TitleScene<>() {
        @Override protected int animate(float width, float height, float seconds, float pointerX, float pointerY) {
            return MapleUiNative.sceneryFrame(width, height, seconds, pointerX, pointerY, frame);
        }

        @Override protected NativeImage prepare(int width, int height, int[] argb) {
            NativeImage image = new NativeImage(width, height, false);
            for (int y = 0, i = 0; y < height; y++) for (int x = 0; x < width; x++) image.setPixel(x, y, argb[i++]);
            return image;
        }

        @Override protected void upload(int index, NativeImage picture) {
            try (picture) {
                TEXTURES[index] = new GpuImage("Maple title background", picture.getWidth(), picture.getHeight(), FilterMode.LINEAR);
                TEXTURES[index].write(picture, 0, 0);
            }
        }

        @Override protected void discard(NativeImage picture) { picture.close(); }

        @Override protected void delete() {
            for (int i = 0; i < TEXTURES.length; i++) {
                if (TEXTURES[i] != null) TEXTURES[i].close();
                TEXTURES[i] = null;
            }
        }
    };

    private SceneRenderer() { }

    /** False while Minecraft's own background still shows behind or instead of the scene. */
    public static boolean covers() { return SCENE.opacity() >= 1f; }

    public static void draw(GuiGraphics g, int width, int height, int mouseX, int mouseY, boolean animated) {
        int count = SCENE.next(width, height, Minecraft.getInstance().getWindow().getWidth(), mouseX, mouseY, animated);
        ScreenRectangle screen = new ScreenRectangle(0, 0, width, height);
        for (int start = 0, end; start < count; start = end) {
            int image = (int) SCENE.quads[start * TitleScene.QUAD];
            end = start + 1;
            while (end < count && (int) SCENE.quads[end * TitleScene.QUAD] == image) end++;
            float[] quads = Arrays.copyOfRange(SCENE.quads, start * TitleScene.QUAD, end * TitleScene.QUAD);
            var texture = TextureSetup.singleTexture(TEXTURES[image].getTextureView(), TEXTURES[image].getSampler());
            ((ElementSink) g).maple$submit(new Element(quads, SCENE.opacity(), new Matrix3x2f(g.pose()), texture, screen));
        }
    }

    /** Frees the images, because a world was opened or the resources were reloaded. */
    public static void release() { SCENE.release(); }

    private record Element(float[] quads, float opacity, Matrix3x2f pose, TextureSetup textureSetup, ScreenRectangle bounds) implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI_TEXTURED; }
        @Override public ScreenRectangle scissorArea() { return null; }

        @Override public void buildVertices(VertexConsumer out) {
            for (int i = 0; i < quads.length; i += TitleScene.QUAD) {
                int color = Math.round(255 * quads[i + 1] * opacity) << 24 | 0xFFFFFF;
                float u0 = quads[i + 10], v0 = quads[i + 11], u1 = quads[i + 12], v1 = quads[i + 13];
                out.addVertexWith2DPose(pose, quads[i + 2], quads[i + 3]).setUv(u0, v0).setColor(color);
                out.addVertexWith2DPose(pose, quads[i + 4], quads[i + 5]).setUv(u0, v1).setColor(color);
                out.addVertexWith2DPose(pose, quads[i + 6], quads[i + 7]).setUv(u1, v1).setColor(color);
                out.addVertexWith2DPose(pose, quads[i + 8], quads[i + 9]).setUv(u1, v0).setColor(color);
            }
        }
    }
}
