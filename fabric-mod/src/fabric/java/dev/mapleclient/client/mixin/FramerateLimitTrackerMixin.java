package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Background FPS. The game has limits of its own for a minimised window and an idle player; the lower one counts. */
@Mixin(FramerateLimitTracker.class)
public abstract class FramerateLimitTrackerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void maple$background(CallbackInfoReturnable<Integer> cir) {
        int limit = PvpHooks.frameLimit(minecraft.isWindowActive(), cir.getReturnValueI());
        if (limit != cir.getReturnValueI()) cir.setReturnValue(limit);
    }
}
