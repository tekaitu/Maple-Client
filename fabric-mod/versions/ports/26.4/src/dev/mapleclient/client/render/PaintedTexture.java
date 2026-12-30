package dev.mapleclient.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.TextureResources;

import java.util.function.Supplier;

/** A picture with its pixels kept in memory, to paint on and send again: what the game's DynamicTexture was until 26.3. Render thread only. */
public final class PaintedTexture implements Textures.Owned {
    private final NativeImage pixels;
    private final TextureResources texture;
    private boolean closed;

    public PaintedTexture(Supplier<String> name, NativeImage pixels) {
        this.pixels = pixels;
        texture = TextureResources.from2dImage(name, pixels);
    }

    public PaintedTexture(String name, int width, int height, boolean zeroed) { this(() -> name, new NativeImage(width, height, zeroed)); }

    public NativeImage getPixels() { return pixels; }

    public void upload() { pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture.texture()); }

    @Override public GpuTextureView textureView() { return texture.textureView(); }
    @Override public GpuSampler sampler() { return texture.sampler(); }
    public GpuTextureView getTextureView() { return textureView(); }
    public GpuSampler getSampler() { return sampler(); }

    @Override public void close() {
        if (closed) return;
        closed = true;
        pixels.close();
        texture.close();
    }
}
