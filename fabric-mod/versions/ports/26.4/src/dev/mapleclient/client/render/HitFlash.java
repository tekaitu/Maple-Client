package dev.mapleclient.client.render;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.util.ARGB;

/** Hit Color: a copy of the game's flash picture with the red half in the chosen colour. The game's own can not be painted on since 26.4. */
public final class HitFlash {
    private static final int SIZE = 16;
    private static PaintedTexture picture;
    /** The colour of the hurt half, or 0 while the game's own picture is used. */
    private static int argb;

    private HitFlash() { }

    public static void paint(int color, int vanilla) {
        argb = color == vanilla ? 0 : color;
        if (argb == 0) return;
        if (picture == null) {
            picture = new PaintedTexture("Maple hit colour", SIZE, SIZE, false);
            for (int y = SIZE / 2; y < SIZE; y++) for (int x = 0; x < SIZE; x++)
                picture.getPixels().setPixel(x, y, ARGB.white((int) ((1 - x / 15f * 0.75f) * 255)));
        }
        for (int y = 0; y < SIZE / 2; y++) for (int x = 0; x < SIZE; x++) picture.getPixels().setPixel(x, y, argb);
        picture.upload();
    }

    public static GpuTextureView picture(GpuTextureView vanilla) { return argb == 0 ? vanilla : picture.textureView(); }
    public static int color(int vanilla) { return argb == 0 ? vanilla : argb; }
}
