package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.visual.SkinShape;
import dev.mapleclient.legacy.mod.SkinPixels;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.PlayerSkinTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 3D Skin Layers: keeps a copy of the picture, which the game gives back as soon as it is in the texture. */
@Mixin(PlayerSkinTexture.class)
public abstract class PlayerSkinTextureMixin implements SkinPixels {
    @Unique private volatile int[] maple$pixels;

    @Override public int[] maple$pixels() { return maple$pixels; }

    @Inject(method = "uploadTexture", at = @At("HEAD"))
    private void maple$keep(NativeImage picture, CallbackInfo ci) {
        int size = SkinShape.SIZE;
        if (picture.method_4307() != size || picture.method_4323() != size) return;
        int[] argb = new int[size * size];
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            int abgr = picture.getColor(x, y);
            argb[y * size + x] = abgr & 0xFF00FF00 | (abgr & 0xFF) << 16 | abgr >> 16 & 0xFF;
        }
        maple$pixels = argb;
    }
}
