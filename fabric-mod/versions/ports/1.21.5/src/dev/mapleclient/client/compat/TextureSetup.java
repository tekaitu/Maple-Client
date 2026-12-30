package dev.mapleclient.client.compat;

import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.TriState;

import java.util.ArrayList;
import java.util.List;

/**
 * A picture of our own for shapes in the interface. Up to 1.21.5 the interface is drawn in batches, and a batch finds its picture by
 * name. So every picture gets a name; the names of deleted pictures are used again. Render thread only.
 */
public record TextureSetup(RenderType batch) {
    private static final List<Named> NAMED = new ArrayList<>();

    /** Stands for a picture that belongs to somebody else: it is neither filtered nor deleted here. */
    private static final class Named extends AbstractTexture {
        TextureSetup setup;

        @Override public void setFilter(boolean blur, boolean mipmap) { }
        @Override public void setFilter(TriState blur, boolean mipmap) { }
        @Override public void close() { }
        GpuTexture shown() { return texture; }
        void show(GpuTexture picture) { texture = picture; }
    }

    public static TextureSetup singleTexture(GpuTexture picture) {
        Named free = null;
        for (int i = 0; i < NAMED.size(); i++) {
            Named named = NAMED.get(i);
            if (named.shown() == picture) return named.setup;
            if (free == null && named.shown().isClosed()) free = named;
        }
        if (free == null) {
            free = new Named();
            ResourceLocation name = ResourceLocation.fromNamespaceAndPath("maple_core", "picture/" + NAMED.size());
            free.setup = new TextureSetup(RenderType.guiTextured(name));
            free.show(picture);
            Minecraft.getInstance().getTextureManager().register(name, free);
            NAMED.add(free);
        } else free.show(picture);
        return free.setup;
    }
}
