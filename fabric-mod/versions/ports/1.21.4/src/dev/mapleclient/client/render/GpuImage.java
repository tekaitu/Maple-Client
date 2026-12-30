package dev.mapleclient.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.mapleclient.client.compat.FilterMode;
import net.minecraft.client.renderer.texture.AbstractTexture;

/** A texture that lives on the graphics card only; {@code DynamicTexture} would keep a second copy of it in memory. Render thread only. */
public final class GpuImage extends AbstractTexture {
    public GpuImage(String name, int width, int height, FilterMode filter) {
        TextureUtil.prepareImage(getId(), width, height);
        setClamp(true);
        setFilter(filter == FilterMode.LINEAR, false);
    }

    public void write(NativeImage image, int x, int y) {
        bind();
        image.upload(0, x, y, 0, 0, image.getWidth(), image.getHeight(), false);
    }
}
