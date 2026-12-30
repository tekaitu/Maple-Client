package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Perspective: particles face the camera. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Inject(method = "update(Lnet/minecraft/entity/player/PlayerEntity;ZF)V", at = @At("HEAD"))
    private static void maple$beginCamera(PlayerEntity player, boolean front, float far, CallbackInfo ci) { LegacyMods.beginCamera(); }

    @Inject(method = "update(Lnet/minecraft/entity/player/PlayerEntity;ZF)V", at = @At("RETURN"))
    private static void maple$endCamera(PlayerEntity player, boolean front, float far, CallbackInfo ci) { LegacyMods.endCamera(); }
}
