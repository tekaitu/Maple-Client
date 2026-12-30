package dev.mapleclient.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * Pictures of Maple under a name of the game. Since 26.4 the game only borrows a picture that a mod made, so Maple closes its own, as the game
 * used to do. Render thread only.
 */
public final class Textures {
    public interface Owned extends TextureHandle, AutoCloseable {
        @Override void close();
    }

    private static final Map<Identifier, Owned> OWNED = new HashMap<>();

    private Textures() { }

    public static void register(Identifier name, Owned texture) {
        Minecraft.getInstance().getTextureManager().registerProvider(name, new ExternalTextureProvider(texture, (id, folder) -> { }));
        Owned old = OWNED.put(name, texture);
        if (old != null && old != texture) old.close();
    }

    public static void release(Identifier name) {
        Minecraft.getInstance().getTextureManager().release(name);
        Owned old = OWNED.remove(name);
        if (old != null) old.close();
    }
}
