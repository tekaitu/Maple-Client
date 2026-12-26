package dev.mapleclient.client.nativeui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.systems.RenderSystem;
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
import org.joml.Vector2f;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.ArrayList;

/**
 * Region-limited Minecraft backend for Maple-UI backdrop blur.
 * It snapshots only the requested rectangle into a temporary target, runs Minecraft's
 * built-in box blur shader, draws the result, then releases the target before returning.
 */
final class MapleUiBlurRenderer implements AutoCloseable {
    private record ChainHandle(PostChain chain, CachedOrthoProjectionMatrixBuffer projection) { }
    private static final class TargetSlot {
        final Identifier id;
        final TextureTarget target;
        final TargetTexture texture;
        TargetSlot(Identifier id, int width, int height) {
            this.id = id;
            target = new TextureTarget("Maple UI region backdrop", width, height, false);
            texture = new TargetTexture();
            texture.bind(target);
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
    private final java.util.LinkedHashMap<Integer, ChainHandle> chains = new java.util.LinkedHashMap<>();
    private final ArrayList<TargetSlot> targets = new ArrayList<>();
    private int frameCursor;

    void beginFrame() { frameCursor = 0; }

    void draw(GuiGraphics graphics, float x, float y, float width, float height, float logicalRadius) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(width) || !Float.isFinite(height)
            || !Float.isFinite(logicalRadius) || width <= 0 || height <= 0 || logicalRadius <= 0) return;

        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget main = minecraft.getMainRenderTarget();
        int guiWidth = Math.max(1, minecraft.getWindow().getGuiScaledWidth());
        int guiHeight = Math.max(1, minecraft.getWindow().getGuiScaledHeight());
        float scaleX = (float) main.width / guiWidth;
        float scaleY = (float) main.height / guiHeight;
        var matrix = graphics.pose();
        Vector2f topLeft = matrix.transformPosition(x, y, new Vector2f());
        Vector2f bottomRight = matrix.transformPosition(x + width, y + height, new Vector2f());

        // Keep work proportional to the small requested region and cap the shader radius.
        int blurRadius = Math.max(1, Math.min(32, Math.round(logicalRadius * Math.max(scaleX, scaleY))));
        int padding = blurRadius * 2;
        int sourceX = Math.max(0, (int) Math.floor(topLeft.x * scaleX) - padding);
        int sourceY = Math.max(0, (int) Math.floor(topLeft.y * scaleY) - padding);
        int sourceRight = Math.min(main.width, (int) Math.ceil(bottomRight.x * scaleX) + padding);
        int sourceBottom = Math.min(main.height, (int) Math.ceil(bottomRight.y * scaleY) + padding);
        int targetWidth = sourceRight - sourceX;
        int targetHeight = sourceBottom - sourceY;
        if (targetWidth <= 0 || targetHeight <= 0) return;

        TextureTarget snapshot = null;
        try {
            if (targetWidth > 8192 || targetHeight > 8192 || (long) targetWidth * targetHeight > 8_000_000L) return;
            ChainHandle effect = ensureChain(minecraft, blurRadius);
            TargetSlot slot = acquireTarget(minecraft, targetWidth, targetHeight);
            if (slot == null) return;
            snapshot = slot.target;
            RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                main.getColorTexture(), snapshot.getColorTexture(), 0, 0, 0,
                sourceX, sourceY, targetWidth, targetHeight);
            effect.chain().process(snapshot, GraphicsResourceAllocator.UNPOOLED);

            float drawX = x - (topLeft.x * scaleX - sourceX) / scaleX;
            float drawY = y - (topLeft.y * scaleY - sourceY) / scaleY;
            int drawWidth = Math.max(1, Math.round(targetWidth / scaleX));
            int drawHeight = Math.max(1, Math.round(targetHeight / scaleY));
            graphics.enableScissor(Math.round(x), Math.round(y), Math.round(x + width), Math.round(y + height));
            graphics.blit(RenderPipelines.GUI_TEXTURED, slot.id,
                Math.round(drawX), Math.round(drawY), 0.0f, 0.0f,
                drawWidth, drawHeight, targetWidth, targetHeight, targetWidth, targetHeight, -1);
            // Keep the temporary texture alive until Minecraft resolves this GUI stratum.
            graphics.nextStratum();
            graphics.disableScissor();
        } catch (RuntimeException | LinkageError error) {
            try { graphics.disableScissor(); } catch (RuntimeException ignored) { }
            clearChains();
            MapleUiNative.logBlurFailure(error);
        }
    }

    private TargetSlot acquireTarget(Minecraft minecraft, int width, int height) {
        if (frameCursor >= 16) return null;
        int slot = frameCursor++;
        if (slot == targets.size()) {
            String session = Integer.toUnsignedString(System.identityHashCode(this), 36);
            Identifier id = Identifier.fromNamespaceAndPath("maple_ui", "region_blur/" + session + "/" + slot);
            TargetSlot created = new TargetSlot(id, width, height);
            targets.add(created);
            minecraft.getTextureManager().register(id, created.texture);
        }
        TargetSlot targetSlot = targets.get(slot);
        TextureTarget target = targetSlot.target;
        if (target.width != width || target.height != height) target.resize(width, height);
        targetSlot.texture.bind(target);
        if (minecraft.getTextureManager().getTexture(targetSlot.id) != targetSlot.texture) {
            minecraft.getTextureManager().register(targetSlot.id, targetSlot.texture);
        }
        return targetSlot;
    }

    private ChainHandle ensureChain(Minecraft minecraft, int radius) {
        ChainHandle cached = chains.get(radius);
        if (cached != null) return cached;
        if (chains.size() >= 8) {
            Integer oldest = chains.keySet().iterator().next();
            closeHandle(chains.remove(oldest));
        }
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
            ChainHandle handle = new ChainHandle(chain, projection);
            chains.put(radius, handle);
            return handle;
        } catch (Exception error) {
            projection.close();
            throw new IllegalStateException("Minecraft could not create the Maple UI blur chain", error);
        }
    }

    private void clearChains() {
        for (ChainHandle handle : chains.values()) closeHandle(handle);
        chains.clear();
    }

    private static void closeHandle(ChainHandle handle) {
        if (handle != null) {
            handle.chain().close();
            handle.projection().close();
        }
    }

    @Override public void close() {
        clearChains();
        Minecraft minecraft = Minecraft.getInstance();
        for (TargetSlot target : targets) {
            minecraft.getTextureManager().release(target.id);
            target.target.destroyBuffers();
        }
        targets.clear();
    }
}
