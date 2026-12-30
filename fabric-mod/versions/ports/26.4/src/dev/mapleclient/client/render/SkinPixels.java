package dev.mapleclient.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.mapleclient.core.visual.SkinShape;
import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The pixels of downloaded skins, for the raised second layer. Since 26.4 the game drops them as soon as the graphics card has them. */
public final class SkinPixels {
    private static final Map<Identifier, int[]> DOWNLOADED = new ConcurrentHashMap<>();

    private SkinPixels() { }

    public static void downloaded(Identifier skin, NativeImage image) {
        if (image.getWidth() == SkinShape.SIZE && image.getHeight() == SkinShape.SIZE) DOWNLOADED.put(skin, image.getPixels());
    }

    /** Null for a skin that comes from the game's own files or a resource pack. */
    public static int[] of(Identifier skin) { return DOWNLOADED.get(skin); }
}
