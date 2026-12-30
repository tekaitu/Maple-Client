package dev.mapleclient.client.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.ArrayList;
import java.util.List;

/**
 * A picture of our own for shapes in the interface. The interface is drawn in batches, and a batch finds its picture by name, so
 * every texture number gets a name. The driver uses the numbers of deleted textures again, so the list stays short. Render thread only.
 */
public record TextureSetup(int texture, RenderType batch) {
    private static final List<TextureSetup> NAMED = new ArrayList<>();

    /** Stands for a texture that belongs to somebody else: it is neither filtered nor deleted here. */
    private static final class Named extends AbstractTexture {
        Named(int texture) { id = texture; }
        @Override public void setFilter(boolean blur, boolean mipmap) { }
        @Override public void load(ResourceManager resources) { }
        @Override public void releaseId() { }
        @Override public void close() { }
    }

    public static TextureSetup singleTexture(int texture) {
        for (int i = 0; i < NAMED.size(); i++) if (NAMED.get(i).texture == texture) return NAMED.get(i);
        ResourceLocation name = ResourceLocation.fromNamespaceAndPath("maple_core", "picture/" + texture);
        Minecraft.getInstance().getTextureManager().register(name, new Named(texture));
        TextureSetup setup = new TextureSetup(texture, RenderType.guiTextured(name));
        NAMED.add(setup);
        return setup;
    }
}
