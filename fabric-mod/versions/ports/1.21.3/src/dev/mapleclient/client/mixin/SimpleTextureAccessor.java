package dev.mapleclient.client.mixin;

import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which file a texture came from; the game says so itself since 1.21.4. */
@Mixin(SimpleTexture.class)
public interface SimpleTextureAccessor {
    @Accessor("location") ResourceLocation maple$file();
}
