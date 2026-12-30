package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import dev.mapleclient.client.render.SkinPixels;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.core.ClientAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/** 3D Skin Layers: reads a downloaded skin before the game lets go of its pixels. */
@Mixin(SkinTextureDownloader.class)
public class SkinPixelsMixin {
    @Inject(method = "registerTextureInManager", at = @At("HEAD"))
    private void maple$keep(ClientAsset.Texture skin, NativeImage image, CallbackInfoReturnable<CompletableFuture<ClientAsset.Texture>> cir) {
        SkinPixels.downloaded(skin.texturePath(), image);
    }
}
