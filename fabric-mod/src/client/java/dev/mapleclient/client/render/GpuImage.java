package dev.mapleclient.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.renderer.texture.AbstractTexture;

/** A texture that lives on the graphics card only; {@code DynamicTexture} would keep a second copy of it in memory. Render thread only. */
public final class GpuImage extends AbstractTexture {
    public GpuImage(String name, int width, int height, FilterMode filter) {
        var device = RenderSystem.getDevice();
        texture = device.createTexture(name, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, width, height, 1, 1);
        textureView = device.createTextureView(texture);
        sampler = RenderSystem.getSamplerCache().getClampToEdge(filter);
    }

    public void write(NativeImage image, int x, int y) {
        RenderSystem.getDevice().createCommandEncoder()
            .writeToTexture(texture, image, 0, 0, x, y, image.getWidth(), image.getHeight(), 0, 0);
    }
}
