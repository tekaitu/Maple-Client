package dev.mapleclient.client.nativeui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.mapleclient.core.render.RoundedRows;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostChainConfig;
import net.minecraft.client.renderer.CachedOrthoProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.UniformValue;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.joml.Vector2f;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Backdrop blur for Maple-UI surfaces. The first surface of a frame copies what the game has drawn and blurs the copy with
 * Minecraft's own box blur; every surface with the same radius then shows its part of that copy.
 *
 * <p>The whole screen is copied, not just the area behind a surface: Minecraft 1.21.11 passes a size where OpenGL expects the far
 * corner, so {@code copyTextureToTexture} is only right when it starts at the origin, and distorts the image otherwise.
 */
final class MapleUiBlurRenderer implements AutoCloseable {
    private static final int MAX_RADII = 4;
    /** Enough for 5K; larger screens get no blur instead of a very large copy. */
    private static final long MAX_PIXELS = 16_000_000L;

    private static final class Backdrop {
        final PostChain chain;
        final CachedOrthoProjectionMatrixBuffer projection;
        final Identifier id;
        final TargetTexture texture = new TargetTexture();
        TextureTarget target;
        boolean captured;
        Backdrop(PostChain chain, CachedOrthoProjectionMatrixBuffer projection, Identifier id) {
            this.chain = chain;
            this.projection = projection;
            this.id = id;
        }
    }
    private static final class TargetTexture extends AbstractTexture {
        void bind(TextureTarget target) {
            texture = target.getColorTexture();
            textureView = target.getColorTextureView();
            sampler = RenderSystem.getSamplerCache().getClampToEdge(com.mojang.blaze3d.textures.FilterMode.LINEAR);
        }
        @Override public void close() { texture = null; textureView = null; sampler = null; }
    }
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
                graphics.blit(RenderPipelines.GUI_TEXTURED, backdrop.id, left + inset, top + start, from.x * scaleX, main.height - from.y * scaleY,
                    right - left - 2 * inset, end - start, Math.round((to.x - from.x) * scaleX), -Math.round((to.y - from.y) * scaleY),
                    main.width, main.height, -1);
            });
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
                release(minecraft, oldest.getValue());
            }
            backdrop = create(minecraft, radius);
            backdrops.put(radius, backdrop);
        }
        if (backdrop.captured) return backdrop;
        if (backdrop.target == null) backdrop.target = new TextureTarget("Maple UI backdrop", main.width, main.height, false);
        else if (backdrop.target.width != main.width || backdrop.target.height != main.height) backdrop.target.resize(main.width, main.height);
        backdrop.texture.bind(backdrop.target);
        if (minecraft.getTextureManager().getTexture(backdrop.id) != backdrop.texture) {
            minecraft.getTextureManager().register(backdrop.id, backdrop.texture);
        }
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
            main.getColorTexture(), backdrop.target.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
        backdrop.chain.process(backdrop.target, GraphicsResourceAllocator.UNPOOLED);
        backdrop.captured = true;
        return backdrop;
    }

    private Backdrop create(Minecraft minecraft, int radius) {
        CachedOrthoProjectionMatrixBuffer projection = new CachedOrthoProjectionMatrixBuffer(
            "Maple UI backdrop projection", 0.1f, 1000f, false);

        Identifier main = PostChain.MAIN_TARGET_ID;
        Identifier swap = Identifier.fromNamespaceAndPath("maple_ui", "region_blur_swap");
        Identifier screenQuad = Identifier.withDefaultNamespace("core/screenquad");
        Identifier boxBlur = Identifier.withDefaultNamespace("post/box_blur");
        Map<String, List<UniformValue>> horizontal = Map.of("BlurConfig", List.of(
            new UniformValue.Vec2Uniform(new Vector2f(1.0f, 0.0f)), new UniformValue.FloatUniform(radius)));
        Map<String, List<UniformValue>> vertical = Map.of("BlurConfig", List.of(
            new UniformValue.Vec2Uniform(new Vector2f(0.0f, 1.0f)), new UniformValue.FloatUniform(radius)));
        PostChainConfig.Pass passX = new PostChainConfig.Pass(screenQuad, boxBlur,
            List.of(new PostChainConfig.TargetInput("In", main, false, true)), swap, horizontal);
        PostChainConfig.Pass passY = new PostChainConfig.Pass(screenQuad, boxBlur,
            List.of(new PostChainConfig.TargetInput("In", swap, false, true)), main, vertical);
        PostChainConfig config = new PostChainConfig(
            Map.of(swap, new PostChainConfig.InternalTarget(Optional.empty(), Optional.empty(), false, 0)),
            List.of(passX, passY));
        try {
            PostChain chain = PostChain.load(config, minecraft.getTextureManager(), Set.of(main),
                Identifier.fromNamespaceAndPath("maple_ui", "region_blur"), projection);
            String session = Integer.toUnsignedString(System.identityHashCode(this), 36);
            return new Backdrop(chain, projection, Identifier.fromNamespaceAndPath("maple_ui", "backdrop/" + session + "/" + radius));
        } catch (Exception error) {
            projection.close();
            throw new IllegalStateException("Minecraft could not create the Maple UI blur chain", error);
        }
    }

    private static void release(Minecraft minecraft, Backdrop backdrop) {
        minecraft.getTextureManager().release(backdrop.id);
        backdrop.chain.close();
        backdrop.projection.close();
        if (backdrop.target != null) backdrop.target.destroyBuffers();
    }

    @Override public void close() {
        Minecraft minecraft = Minecraft.getInstance();
        for (Backdrop backdrop : backdrops.values()) release(minecraft, backdrop);
        backdrops.clear();
    }
}
