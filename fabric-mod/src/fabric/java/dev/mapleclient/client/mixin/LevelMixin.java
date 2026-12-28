package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Time and weather as the player chose to see them. {@link PvpHooks} leaves the integrated server's levels alone. */
@Mixin(Level.class)
public abstract class LevelMixin {
    @Inject(method = "getDayTime", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$dayTime(CallbackInfoReturnable<Long> cir) {
        long real = cir.getReturnValueJ(), shown = PvpHooks.dayTime((Level) (Object) this, real);
        if (shown != real) cir.setReturnValue(shown);
    }

    @Inject(method = "getRainLevel", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$rain(float partialTick, CallbackInfoReturnable<Float> cir) {
        float real = cir.getReturnValueF(), shown = PvpHooks.rain((Level) (Object) this, real);
        if (shown != real) cir.setReturnValue(shown);
    }

    @Inject(method = "getThunderLevel", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$thunder(float partialTick, CallbackInfoReturnable<Float> cir) {
        float real = cir.getReturnValueF(), shown = PvpHooks.thunder((Level) (Object) this, real);
        if (shown != real) cir.setReturnValue(shown);
    }
}
