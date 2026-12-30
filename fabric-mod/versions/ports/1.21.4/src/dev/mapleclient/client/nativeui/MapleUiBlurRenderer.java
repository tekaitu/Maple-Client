package dev.mapleclient.client.nativeui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.mapleclient.client.render.Quads;
import dev.mapleclient.client.render.ScreenPass;
import dev.mapleclient.core.render.RoundedRows;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import dev.mapleclient.client.compat.TextureSetup;
import org.joml.Vector3f;

import java.util.Map;

/**
 * Backdrop blur for Maple-UI surfaces. The first surface of a frame blurs what the game has drawn with Minecraft's own box blur
 * into a picture of its own; every surface with the same radius then shows its part of that picture.
 *
 * <p>The picture has half the width and height of the screen unless the radius is very small. A blurred picture has no detail that
 * would need more, and the graphics card has a quarter of the pixels to fill.
 */
final class MapleUiBlurRenderer implements AutoCloseable {
    private static final int MAX_RADII = 4;
    /** Enough for 5K; larger screens get no blur instead of very large pictures. */
    private static final long MAX_PIXELS = 16_000_000L;
    /** From this radius in screen pixels on, half the size is enough. */
    private static final int HALF_SIZE_RADIUS = 6;
    /** Minecraft's own box blur: every sample lies between two pixels, so the graphics card mixes them. */
    private static final String BLUR = """
        void main() {
            vec4 blurred = vec4(0.0);
            float radius = values.z;
            for (float a = -radius + 0.5; a <= radius; a += 2.0) blurred += texture(first, at + values.xy * a);
            blurred += texture(first, at + values.xy * radius) / 2.0;
            color = blurred / (radius + 0.5);
        }
        """;
    private static ScreenPass pass;

    private static final class Backdrop {
        final int divisor;
        /** The screen blurred sideways, and that blurred up and down. */
        ScreenPass.Picture rows, result;
        boolean captured;
        Backdrop(int divisor) { this.divisor = divisor; }
        void free() {
            if (rows != null) rows.close();
            if (result != null) result.close();
            rows = result = null;
        }
        TextureSetup texture() {
            return TextureSetup.singleTexture(result.texture);
        }
    }
    private final Quads quads = new Quads();
    /** By blur radius in screen pixels, oldest first. */
    private final java.util.LinkedHashMap<Integer, Backdrop> backdrops = new java.util.LinkedHashMap<>();

    void beginFrame() { for (Backdrop backdrop : backdrops.values()) backdrop.captured = false; }

    void draw(GuiGraphics graphics, float x, float y, float width, float height, float logicalRadius, float corner) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(width) || !Float.isFinite(height)
            || !Float.isFinite(logicalRadius) || width <= 0 || height <= 0 || logicalRadius <= 0) return;

        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget main = minecraft.getMainRenderTarget();
        if ((long) main.width * main.height > MAX_PIXELS) return;
        float scaleX = (float) main.width / Math.max(1, minecraft.getWindow().getGuiScaledWidth());
        float scaleY = (float) main.height / Math.max(1, minecraft.getWindow().getGuiScaledHeight());
        // In screen pixels, so that rounded corners are smooth at every GUI scale.
        int left = Math.round(x * scaleX), top = Math.round(y * scaleY);
        int right = Math.round((x + width) * scaleX), bottom = Math.round((y + height) * scaleY);
        if (right <= left || bottom <= top) return;
        var matrix = graphics.pose();

        try {
            Backdrop backdrop = capture(main, Math.max(1, Math.min(32, Math.round(logicalRadius * Math.max(scaleX, scaleY)))));
            if (backdrop == null) return;
            matrix.pushPose();
            matrix.scale(1 / scaleX, 1 / scaleY, 1);
            RoundedRows.of(right - left, bottom - top, corner * scaleX, (inset, start, end) -> {
                Vector3f from = matrix.last().pose().transformPosition(left + inset, top + start, 0, new Vector3f());
                Vector3f to = matrix.last().pose().transformPosition(right - inset, top + end, 0, new Vector3f());
                // Textures start at the bottom row, the screen at the top one.
                quads.add(left + inset, top + start, right - inset, top + end, from.x * scaleX / main.width, 1 - from.y * scaleY / main.height,
                    to.x * scaleX / main.width, 1 - to.y * scaleY / main.height, -1, -1);
            });
            quads.submit(graphics, backdrop.texture());
            matrix.popPose();
        } catch (RuntimeException | LinkageError error) {
            close();
            MapleUiNative.logBlurFailure(error);
        }
    }

    /** The blurred screen for a radius, made once per frame; null when a frame uses more radii than are kept. */
    private Backdrop capture(RenderTarget main, int radius) {
        Backdrop backdrop = backdrops.get(radius);
        if (backdrop == null) {
            if (backdrops.size() >= MAX_RADII) {
                Map.Entry<Integer, Backdrop> oldest = backdrops.entrySet().iterator().next();
                if (oldest.getValue().captured) return null;
                backdrops.remove(oldest.getKey());
                release(oldest.getValue());
            }
            backdrop = new Backdrop(radius >= HALF_SIZE_RADIUS ? 2 : 1);
            backdrops.put(radius, backdrop);
        }
        if (backdrop.captured) return backdrop;
        int width = Math.max(1, main.width / backdrop.divisor), height = Math.max(1, main.height / backdrop.divisor);
        if (backdrop.result == null || backdrop.result.width != width || backdrop.result.height != height) {
            backdrop.free();
            backdrop.rows = new ScreenPass.Picture(width, height);
            backdrop.result = new ScreenPass.Picture(width, height);
        }
        if (pass == null) pass = new ScreenPass(BLUR);
        int screen = main.getColorTextureId();
        main.setFilterMode(org.lwjgl.opengl.GL11.GL_LINEAR);
        pass.draw(backdrop.rows.framebuffer, width, height, screen, 0, 1f / main.width, 0, radius, 0);
        main.setFilterMode(org.lwjgl.opengl.GL11.GL_NEAREST);
        pass.draw(backdrop.result.framebuffer, width, height, backdrop.rows.texture, 0, 0, 1f / height, Math.round(radius / (float) backdrop.divisor), 0);
        backdrop.captured = true;
        return backdrop;
    }

    private static void release(Backdrop backdrop) {
        backdrop.free();
    }

    @Override public void close() {
        for (Backdrop backdrop : backdrops.values()) release(backdrop);
        backdrops.clear();
    }
}
