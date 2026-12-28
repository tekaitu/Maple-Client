package dev.mapleclient.legacy.mixin;

import net.minecraft.client.texture.PlayerSkinTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.awt.image.BufferedImage;

@Mixin(PlayerSkinTexture.class)
public interface PlayerSkinTextureAccessor {
    /** The downloaded skin, or null until it is there. */
    @Accessor("field_6550") BufferedImage maple$image();
}
