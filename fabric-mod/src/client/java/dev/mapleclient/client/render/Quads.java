package dev.mapleclient.client.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

import java.util.Arrays;

/**
 * Collects textured rectangles and hands them to Minecraft as one GUI element.
 *
 * <p>Minecraft compares the area of each new element with those of the elements already on the screen, so the time a page needs
 * grows with the square of their number. A rounded panel drawn piece by piece is seven elements; here it is one.
 */
public final class Quads {
    /** x0, y0, x1, y1, u0, v0, u1, v1. */
    private static final int FLOATS = 8;
    private float[] corners = new float[FLOATS * 16];
    private int[] colors = new int[2 * 16];
    private int count;

    public boolean isEmpty() { return count == 0; }

    /** A rectangle in the current space of the graphics it is submitted to, with a colour for its left and its right edge. */
    public void add(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int left, int right) {
        if (x1 <= x0 || y1 <= y0) return;
        if (count * 2 == colors.length) {
            corners = Arrays.copyOf(corners, corners.length * 2);
            colors = Arrays.copyOf(colors, colors.length * 2);
        }
        int at = count * FLOATS;
        corners[at] = x0; corners[at + 1] = y0; corners[at + 2] = x1; corners[at + 3] = y1;
        corners[at + 4] = u0; corners[at + 5] = v0; corners[at + 6] = u1; corners[at + 7] = v1;
        colors[count * 2] = left;
        colors[count * 2 + 1] = right;
        count++;
    }

    /** Draws what was collected, in the order it was added, and starts over. */
    public void submit(GuiGraphics g, TextureSetup texture) {
        if (count == 0) return;
        float[] quads = Arrays.copyOf(corners, count * FLOATS);
        int[] tints = Arrays.copyOf(colors, count * 2);
        count = 0;
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        ElementSink sink = (ElementSink) g;
        ScreenRectangle scissor = sink.maple$clip(), bounds = bounds(quads, pose);
        if (scissor != null) bounds = scissor.intersection(bounds);
        if (bounds != null) sink.maple$submit(new Element(quads, tints, pose, texture, scissor, bounds));
    }

    /**
     * The whole GUI units that the rectangles touch. Minecraft decides from this what lies on top of what, so it must not be too
     * small: Minecraft's own rounding can lose the last fraction of a unit, which used to hide the right edge of thin outlines.
     */
    static ScreenRectangle bounds(float[] quads, Matrix3x2fc pose) {
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < quads.length; i += FLOATS) {
            for (int corner = 0; corner < 4; corner++) {
                float x = quads[i + (corner & 1) * 2], y = quads[i + 1 + (corner & 2)];
                float sx = pose.m00() * x + pose.m10() * y + pose.m20(), sy = pose.m01() * x + pose.m11() * y + pose.m21();
                left = Math.min(left, sx); right = Math.max(right, sx);
                top = Math.min(top, sy); bottom = Math.max(bottom, sy);
            }
        }
        // An edge that is on a whole unit except for rounding belongs to that unit.
        int x0 = (int) Math.floor(left + 0.01f), y0 = (int) Math.floor(top + 0.01f);
        return new ScreenRectangle(x0, y0, Math.max(1, (int) Math.ceil(right - 0.01f) - x0), Math.max(1, (int) Math.ceil(bottom - 0.01f) - y0));
    }

    private record Element(float[] quads, int[] tints, Matrix3x2f pose, TextureSetup textureSetup, ScreenRectangle scissorArea,
                           ScreenRectangle bounds) implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI_TEXTURED; }

        @Override public void buildVertices(VertexConsumer out) {
            for (int i = 0, tint = 0; i < quads.length; i += FLOATS, tint += 2) {
                float x0 = quads[i], y0 = quads[i + 1], x1 = quads[i + 2], y1 = quads[i + 3];
                float u0 = quads[i + 4], v0 = quads[i + 5], u1 = quads[i + 6], v1 = quads[i + 7];
                int left = tints[tint], right = tints[tint + 1];
                out.addVertexWith2DPose(pose, x0, y0).setUv(u0, v0).setColor(left);
                out.addVertexWith2DPose(pose, x0, y1).setUv(u0, v1).setColor(left);
                out.addVertexWith2DPose(pose, x1, y1).setUv(u1, v1).setColor(right);
                out.addVertexWith2DPose(pose, x1, y0).setUv(u1, v0).setColor(right);
            }
        }
    }
}
