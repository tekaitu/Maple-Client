package dev.mapleclient.client.nativeui;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.resource.ResourceHandle;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import dev.mapleclient.client.render.Quads;
import dev.mapleclient.core.render.RoundedRows;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostChainConfig;
import net.minecraft.client.renderer.CachedOrthoProjectionMatrixBuffer;
import net.minecraft.client.renderer.UniformValue;
import net.minecraft.resources.Identifier;
import org.joml.Vector2f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    private static final Identifier SCREEN = PostChain.MAIN_TARGET_ID;
    private static final Identifier ROWS = Identifier.fromNamespaceAndPath("maple_ui", "backdrop_rows");
    private static final Identifier RESULT = Identifier.fromNamespaceAndPath("maple_ui", "backdrop");

    private static final class Backdrop {
        final PostChain chain;
        final CachedOrthoProjectionMatrixBuffer projection;
        final int divisor;
        /** The screen blurred sideways, and that blurred up and down. */
        TextureTarget rows, result;
        boolean captured;
        Backdrop(PostChain chain, CachedOrthoProjectionMatrixBuffer projection, int divisor) {
            this.chain = chain;
            this.projection = projection;
            this.divisor = divisor;
        }
        void free() {
            if (rows != null) rows.destroyBuffers();
            if (result != null) result.destroyBuffers();
            rows = result = null;
        }
        TextureSetup texture() {
            return TextureSetup.singleTexture(result.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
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
            Backdrop backdrop = capture(minecraft, main, Math.max(1, Math.min(32, Math.round(logicalRadius * Math.max(scaleX, scaleY)))));
            if (backdrop == null) return;
            matrix.pushMatrix();
            matrix.scale(1 / scaleX, 1 / scaleY);
            RoundedRows.of(right - left, bottom - top, corner * scaleX, (inset, start, end) -> {
                Vector2f from = matrix.transformPosition(left + inset, top + start, new Vector2f());
                Vector2f to = matrix.transformPosition(right - inset, top + end, new Vector2f());
                // Textures start at the bottom row, the screen at the top one.
                quads.add(left + inset, top + start, right - inset, top + end, from.x * scaleX / main.width, 1 - from.y * scaleY / main.height,
                    to.x * scaleX / main.width, 1 - to.y * scaleY / main.height, -1, -1);
            });
            quads.submit(graphics, backdrop.texture());
            matrix.popMatrix();
            // What follows is drawn on top of the blur.
            graphics.nextStratum();
        } catch (RuntimeException | LinkageError error) {
            close();
            MapleUiNative.logBlurFailure(error);
        }
    }

    /** The blurred screen for a radius, made once per frame; null when a frame uses more radii than are kept. */
    private Backdrop capture(Minecraft minecraft, RenderTarget main, int radius) {
        Backdrop backdrop = backdrops.get(radius);
        if (backdrop == null) {
            if (backdrops.size() >= MAX_RADII) {
                Map.Entry<Integer, Backdrop> oldest = backdrops.entrySet().iterator().next();
                if (oldest.getValue().captured) return null;
                backdrops.remove(oldest.getKey());
                release(oldest.getValue());
            }
            backdrop = create(minecraft, radius);
            backdrops.put(radius, backdrop);
        }
        if (backdrop.captured) return backdrop;
        int width = Math.max(1, main.width / backdrop.divisor), height = Math.max(1, main.height / backdrop.divisor);
        if (backdrop.result == null || backdrop.result.width != width || backdrop.result.height != height) {
            backdrop.free();
            backdrop.rows = new TextureTarget("Maple UI backdrop rows", width, height, false);
            backdrop.result = new TextureTarget("Maple UI backdrop", width, height, false);
        }
        FrameGraphBuilder frame = new FrameGraphBuilder();
        Targets targets = new Targets();
        targets.replace(SCREEN, frame.importExternal("screen", main));
        targets.replace(ROWS, frame.importExternal("rows", backdrop.rows));
        targets.replace(RESULT, frame.importExternal("result", backdrop.result));
        backdrop.chain.addToFrame(frame, main.width, main.height, targets);
        frame.execute(GraphicsResourceAllocator.UNPOOLED);
        backdrop.captured = true;
        return backdrop;
    }

    private static final class Targets implements PostChain.TargetBundle {
        private final Map<Identifier, ResourceHandle<RenderTarget>> handles = new HashMap<>();
        @Override public void replace(Identifier id, ResourceHandle<RenderTarget> handle) { handles.put(id, handle); }
        @Override public ResourceHandle<RenderTarget> get(Identifier id) { return handles.get(id); }
    }

    private Backdrop create(Minecraft minecraft, int radius) {
        CachedOrthoProjectionMatrixBuffer projection = new CachedOrthoProjectionMatrixBuffer(
            "Maple UI backdrop projection", 0.1f, 1000f, false);

        int divisor = radius >= HALF_SIZE_RADIUS ? 2 : 1;
        Identifier screenQuad = Identifier.withDefaultNamespace("core/screenquad");
        Identifier boxBlur = Identifier.withDefaultNamespace("post/box_blur");
        Map<String, List<UniformValue>> horizontal = Map.of("BlurConfig", List.of(
            new UniformValue.Vec2Uniform(new Vector2f(1.0f, 0.0f)), new UniformValue.FloatUniform(radius)));
        Map<String, List<UniformValue>> vertical = Map.of("BlurConfig", List.of(
            new UniformValue.Vec2Uniform(new Vector2f(0.0f, 1.0f)), new UniformValue.FloatUniform(radius / (float) divisor)));
        PostChainConfig.Pass passX = new PostChainConfig.Pass(screenQuad, boxBlur,
            List.of(new PostChainConfig.TargetInput("In", SCREEN, false, true)), ROWS, horizontal);
        PostChainConfig.Pass passY = new PostChainConfig.Pass(screenQuad, boxBlur,
            List.of(new PostChainConfig.TargetInput("In", ROWS, false, true)), RESULT, vertical);
        PostChainConfig config = new PostChainConfig(Map.of(), List.of(passX, passY));
        try {
            PostChain chain = PostChain.load(config, minecraft.getTextureManager(), Set.of(SCREEN, ROWS, RESULT),
                Identifier.fromNamespaceAndPath("maple_ui", "region_blur"), projection);
            return new Backdrop(chain, projection, divisor);
        } catch (Exception error) {
            projection.close();
            throw new IllegalStateException("Minecraft could not create the Maple UI blur chain", error);
        }
    }

    private static void release(Backdrop backdrop) {
        backdrop.chain.close();
        backdrop.projection.close();
        backdrop.free();
    }

    @Override public void close() {
        for (Backdrop backdrop : backdrops.values()) release(backdrop);
        backdrops.clear();
    }
}
