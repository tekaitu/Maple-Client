package dev.mapleclient.client.compat;

import com.mojang.blaze3d.platform.NativeImage;

/** Pixels as 0xAARRGGBB. Up to 1.21.1 the game's pictures speak of 0xAABBGGRR. */
public final class Pixels {
    private Pixels() { }

    private static int swap(int color) { return color & 0xFF00FF00 | (color & 0xFF) << 16 | color >> 16 & 0xFF; }

    public static int get(NativeImage image, int x, int y) { return swap(image.getPixelRGBA(x, y)); }

    public static void set(NativeImage image, int x, int y, int argb) { image.setPixelRGBA(x, y, swap(argb)); }

    public static int[] all(NativeImage image) {
        int[] pixels = image.getPixelsRGBA();
        for (int i = 0; i < pixels.length; i++) pixels[i] = swap(pixels[i]);
        return pixels;
    }
}
