package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a picture lies in memory; the game says so itself since 1.21.5. */
@Mixin(NativeImage.class)
public interface NativeImageAccessor {
    @Accessor("pixels") long maple$pixels();
}
