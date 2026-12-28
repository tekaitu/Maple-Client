package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom: narrows the world's field of view, not the hand's. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "getFov(FZ)F", at = @At("RETURN"), cancellable = true)
    private void maple$zoom(float tickDelta, boolean world, CallbackInfoReturnable<Float> cir) {
        if (!world) return;
        float fov = cir.getReturnValueF(), zoomed = LegacyMods.zoom(fov);
        if (zoomed != fov) cir.setReturnValue(zoomed);
    }
}
