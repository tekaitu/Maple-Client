package dev.mapleclient.client.render;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/**
 * Before 1.21.11 a line's width belongs to the whole batch, not to each line. So lines with a width of their own are drawn as a
 * batch of their own. Render thread only.
 */
public final class LineWidth {
    private static float wanted;

    private LineWidth() { }

    /** Lines added from here until {@link #end} get this width; what is waiting is drawn first. */
    public static void begin(MultiBufferSource.BufferSource buffers) { buffers.endBatch(RenderType.lines()); }

    public static void end(MultiBufferSource.BufferSource buffers, float width) {
        wanted = width;
        try { buffers.endBatch(RenderType.lines()); } finally { wanted = 0; }
    }

    public static float of(float vanilla) { return wanted > 0 ? wanted : vanilla; }
}
