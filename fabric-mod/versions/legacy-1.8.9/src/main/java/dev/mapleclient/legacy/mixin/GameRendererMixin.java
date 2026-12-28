package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.entity.player.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom, which narrows the world's field of view but not the hand's; Fullbright; and Perspective's camera. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "transformCamera(F)V", at = @At("HEAD"))
    private void maple$beginCamera(float tickDelta, CallbackInfo ci) { LegacyMods.beginCamera(); }

    @Inject(method = "transformCamera(F)V", at = @At("RETURN"))
    private void maple$endCamera(float tickDelta, CallbackInfo ci) { LegacyMods.endCamera(); }

    @Redirect(method = "render(FJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/ClientPlayerEntity;increaseTransforms(FF)V"))
    private void maple$turn(ClientPlayerEntity player, float yaw, float pitch) {
        if (!LegacyMods.turnCamera(yaw, pitch)) player.increaseTransforms(yaw, pitch);
    }

    @Redirect(method = "updateLightmap(F)V", at = @At(value = "FIELD", target = "Lnet/minecraft/client/option/GameOptions;gamma:F"))
    private float maple$brightness(GameOptions options) { return LegacyMods.brightness(options.gamma); }

    @Inject(method = "getFov(FZ)F", at = @At("RETURN"), cancellable = true)
    private void maple$zoom(float tickDelta, boolean world, CallbackInfoReturnable<Float> cir) {
        if (!world) return;
        float fov = cir.getReturnValueF(), zoomed = LegacyMods.zoom(fov);
        if (zoomed != fov) cir.setReturnValue(zoomed);
    }
}
