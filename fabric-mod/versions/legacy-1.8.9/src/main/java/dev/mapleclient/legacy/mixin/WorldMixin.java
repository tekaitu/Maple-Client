package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Time and weather as the player chose to see them. {@link LegacyMods} leaves the integrated server's worlds alone. */
@Mixin(World.class)
public abstract class WorldMixin {
    @Inject(method = "getSkyAngle(F)F", at = @At("RETURN"), cancellable = true)
    private void maple$time(float tickDelta, CallbackInfoReturnable<Float> cir) {
        float real = cir.getReturnValueF(), shown = LegacyMods.skyAngle((World) (Object) this, real, tickDelta);
        if (shown != real) cir.setReturnValue(shown);
    }

    @Inject(method = "getRainGradient(F)F", at = @At("RETURN"), cancellable = true)
    private void maple$rain(float tickDelta, CallbackInfoReturnable<Float> cir) {
        float real = cir.getReturnValueF(), shown = LegacyMods.rain((World) (Object) this, real);
        if (shown != real) cir.setReturnValue(shown);
    }

    @Inject(method = "getThunderGradient(F)F", at = @At("RETURN"), cancellable = true)
    private void maple$thunder(float tickDelta, CallbackInfoReturnable<Float> cir) {
        float real = cir.getReturnValueF(), shown = LegacyMods.thunder((World) (Object) this, real);
        if (shown != real) cir.setReturnValue(shown);
    }
}
