package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.ClientClockManager;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Time of day as the player chose to see it. Only the client's own clocks are touched. */
@Mixin(ClientClockManager.class)
public abstract class ClientClockManagerMixin {
    @Inject(method = "getTotalTicks", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$dayTime(CallbackInfoReturnable<Long> cir) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long real = cir.getReturnValueJ(), shown = PvpHooks.dayTime(level, real);
        if (shown != real) cir.setReturnValue(shown);
    }
}
