package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom, which narrows the world's field of view but not the hand's, and Fullbright. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Redirect(method = "updateLightmap(F)V", at = @At(value = "FIELD", target = "Lnet/minecraft/client/option/GameOptions;gamma:F"))
    private float maple$brightness(GameOptions options) { return LegacyMods.brightness(options.gamma); }

    @Inject(method = "getFov(FZ)F", at = @At("RETURN"), cancellable = true)
    private void maple$zoom(float tickDelta, boolean world, CallbackInfoReturnable<Float> cir) {
        if (!world) return;
        float fov = cir.getReturnValueF(), zoomed = LegacyMods.zoom(fov);
        if (zoomed != fov) cir.setReturnValue(zoomed);
    }
}
