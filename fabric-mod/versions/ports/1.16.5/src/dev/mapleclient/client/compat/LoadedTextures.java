package dev.mapleclient.client.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;

/** Up to 1.16.5 the game knows a picture only once something has been drawn with it; later releases load it when they are asked. */
public final class LoadedTextures {
    private LoadedTextures() { }

    public static AbstractTexture get(ResourceLocation name) {
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        AbstractTexture known = textures.getTexture(name);
        if (known != null) return known;
        textures.register(name, new SimpleTexture(name));
        return textures.getTexture(name);
    }
}
