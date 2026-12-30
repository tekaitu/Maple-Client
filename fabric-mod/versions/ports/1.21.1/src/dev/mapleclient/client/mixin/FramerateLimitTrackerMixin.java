package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Background FPS. */
@Mixin(Minecraft.class)
public abstract class FramerateLimitTrackerMixin {
    @Shadow public abstract boolean isWindowActive();

    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void maple$background(CallbackInfoReturnable<Integer> cir) {
        int limit = PvpHooks.frameLimit(isWindowActive(), cir.getReturnValueI());
        if (limit != cir.getReturnValueI()) cir.setReturnValue(limit);
    }
}
