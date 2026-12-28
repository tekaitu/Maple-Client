package dev.mapleclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.texture.TextureUtil;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * One texture holding everything Maple menus sample: a white texel for solid fills, corner masks, Inter glyphs and icons. Because
 * every quad reads the same texture, a whole frame can go to the GPU in a single draw call.
 *
 * <p>Images are rasterized at the exact pixel size they are shown at and uploaded once. Render thread only.
 */
final class LegacyAtlas {
    static final int SIZE = 1024;

    /** Where an image landed, plus the offset from its logical origin to its first pixel. */
    static final class Region {
        final int x, y, width, height, offsetX, offsetY;
        Region(int x, int y, int width, int height, int offsetX, int offsetY) {
            this.x = x; this.y = y; this.width = width; this.height = height; this.offsetX = offsetX; this.offsetY = offsetY;
        }
    }

    /** An ARGB image waiting to be stored. */
    static final class Image {
        final int width, height, offsetX, offsetY;
        final int[] argb;
        Image(int width, int height, int offsetX, int offsetY, int[] argb) {
            this.width = width; this.height = height; this.offsetX = offsetX; this.offsetY = offsetY; this.argb = argb;
        }
    }

    private static final Object WHITE = new Object();
    private final Map<Object, Region> regions = new HashMap<Object, Region>();
    private int texture = -1;
    private int shelfX, shelfY, shelfHeight;

    /** Texture id to sample; creates the texture on first use. */
    int texture() {
        if (texture < 0) {
            texture = GL11.glGenTextures();
            TextureUtil.prepareImage(texture, SIZE, SIZE);
            GlStateManager.bindTexture(texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            clear();
        }
        return texture;
    }

    Region white() { return regions.get(WHITE); }

    Region get(Object key) { return regions.get(key); }

    /** Stores an image, or returns null when the atlas is full and the caller has to draw what it has and {@link #clear()}. */
    Region put(Object key, Image image) {
        if (image.width > SIZE || image.height > SIZE) throw new IllegalArgumentException("Image larger than the Maple UI atlas");
        if (shelfX + image.width > SIZE) {
            shelfX = 0;
            shelfY += shelfHeight;
            shelfHeight = 0;
        }
        if (shelfY + image.height > SIZE) return null;
        Region region = new Region(shelfX, shelfY, image.width, image.height, image.offsetX, image.offsetY);
        if (image.width > 0 && image.height > 0) upload(region, image.argb);
        shelfX += image.width;
        shelfHeight = Math.max(shelfHeight, image.height);
        regions.put(key, region);
        return region;
    }

    /** Forgets every image. Quads already queued against the old contents must have been drawn first. */
    void clear() {
        regions.clear();
        shelfX = shelfY = shelfHeight = 0;
        put(WHITE, new Image(1, 1, 0, 0, new int[] {0xFFFFFFFF}));
    }

    /** Deletes the texture. The atlas can be used again afterwards and starts empty. */
    void close() {
        if (texture >= 0) GlStateManager.deleteTexture(texture);
        texture = -1;
        regions.clear();
    }

    private void upload(Region region, int[] argb) {
        IntBuffer pixels = BufferUtils.createIntBuffer(argb.length);
        pixels.put(argb).flip();
        GlStateManager.bindTexture(texture);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, region.x, region.y, region.width, region.height,
            GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
    }
}
