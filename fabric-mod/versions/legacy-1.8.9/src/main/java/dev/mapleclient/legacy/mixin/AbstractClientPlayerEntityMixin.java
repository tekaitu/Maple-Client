package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Field of View: how much speed and a drawn bow change it. The game uses this "speed" for nothing else. */
@Mixin(AbstractClientPlayerEntity.class)
public abstract class AbstractClientPlayerEntityMixin {
    @Inject(method = "getSpeed", at = @At("RETURN"), cancellable = true)
    private void maple$fovFactor(CallbackInfoReturnable<Float> cir) {
        float vanilla = cir.getReturnValueF(), factor = LegacyMods.fovFactor((AbstractClientPlayerEntity) (Object) this, vanilla);
        if (factor != vanilla) cir.setReturnValue(factor);
    }
}
