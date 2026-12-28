package dev.mapleclient.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.slf4j.LoggerFactory;

import java.io.InputStream;

/**
 * The enchantment shine of Minecraft 1.21.11 in a chosen color. The game draws it from purple pictures, so Maple keeps a gray copy of
 * them, made from the active resource pack, and lets the game multiply it with the color.
 *
 * <p>Render thread only.
 */
public final class GlintColor {
    private static final Identifier[] VANILLA = {ItemRenderer.ENCHANTED_GLINT_ITEM, ItemRenderer.ENCHANTED_GLINT_ARMOR};
    private static final DynamicTexture[] GRAY = new DynamicTexture[VANILLA.length];
    private static final Vector4f TINT = new Vector4f();
    private static boolean unreadable;

    private GlintColor() { }

    /** The gray copy of one of the game's shine pictures, or the same picture while the color is not changed. */
    public static GpuTextureView picture(GpuTextureView vanilla) {
        if (!active()) return vanilla;
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        for (int i = 0; i < VANILLA.length; i++) if (textures.getTexture(VANILLA[i]).getTextureView() == vanilla) return GRAY[i].getTextureView();
        return vanilla;
    }

    public static Vector4fc tint(Vector4fc vanilla) {
        if (!active()) return vanilla;
        int argb = PvpHooks.glintColor();
        return TINT.set((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, 1);
    }

    private static boolean active() { return PvpHooks.glintColored() && !unreadable && load(); }

    private static boolean load() {
        if (GRAY[0] != null) return true;
        NativeImage[] images = new NativeImage[VANILLA.length];
        try {
            for (int i = 0; i < VANILLA.length; i++) {
                try (InputStream in = Minecraft.getInstance().getResourceManager().open(VANILLA[i])) { images[i] = gray(NativeImage.read(in)); }
            }
        } catch (Exception e) {
            for (NativeImage image : images) if (image != null) image.close();
            unreadable = true;
            LoggerFactory.getLogger("Maple").warn("Could not read the enchantment shine; it keeps its own color.", e);
            return false;
        }
        for (int i = 0; i < VANILLA.length; i++) GRAY[i] = new DynamicTexture(() -> "Maple enchantment shine", images[i]);
        return true;
    }

    private static NativeImage gray(NativeImage image) {
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            int argb = image.getPixel(x, y);
            int light = Math.max(argb >> 16 & 255, Math.max(argb >> 8 & 255, argb & 255));
            image.setPixel(x, y, argb & 0xFF000000 | light * 0x010101);
        }
        return image;
    }

    /** Forgets the copies, because another resource pack can bring other pictures. */
    public static void release() {
        for (int i = 0; i < GRAY.length; i++) {
            if (GRAY[i] != null) GRAY[i].close();
            GRAY[i] = null;
        }
        unreadable = false;
    }
}
