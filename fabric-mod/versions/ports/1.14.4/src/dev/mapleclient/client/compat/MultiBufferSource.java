package dev.mapleclient.client.compat;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;

/** Collects what is drawn in the same way and sends it to the graphics card together. The game has one itself since 1.15. Render thread only. */
@FunctionalInterface
public interface MultiBufferSource {
    VertexConsumer getBuffer(RenderType type);

    /** The one that everything of Maple shares. */
    static BufferSource shared() { return BufferSource.SHARED; }

    final class BufferSource implements MultiBufferSource, VertexConsumer {
        private static final BufferSource SHARED = new BufferSource();
        private final BufferBuilder corners = new BufferBuilder(65536);
        private final BufferUploader card = new BufferUploader();
        private RenderType now;

        private BufferSource() { }

        @Override public VertexConsumer getBuffer(RenderType type) {
            if (now == type) return this;
            endBatch();
            now = type;
            corners.begin(type.mode, type.format);
            return this;
        }

        public void endBatch() {
            if (now == null) return;
            RenderType type = now;
            now = null;
            corners.end();
            if (corners.getVertexCount() == 0) return;
            type.setup();
            card.end(corners);
            type.clear();
        }

        public void endBatch(RenderType type) { if (now == type) endBatch(); }

        @Override public VertexConsumer vertex(double x, double y, double z) { corners.vertex(x, y, z); return this; }
        @Override public VertexConsumer uv(float u, float v) { corners.uv(u, v); return this; }
        @Override public VertexConsumer color(int red, int green, int blue, int alpha) { corners.color(red, green, blue, alpha); return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { corners.normal(x, y, z); return this; }
        @Override public void endVertex() { corners.endVertex(); }
    }
}
