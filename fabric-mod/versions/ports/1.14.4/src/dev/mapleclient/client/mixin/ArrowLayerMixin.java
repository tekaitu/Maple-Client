package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.entity.layers.ArrowLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Less Clutter: arrows in players are left out. */
@Mixin(ArrowLayer.class)
public abstract class ArrowLayerMixin {
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFFFFFF)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$hideStuckArrows(CallbackInfo ci) { if (PvpHooks.hidesStuckArrows()) ci.cancel(); }
}
