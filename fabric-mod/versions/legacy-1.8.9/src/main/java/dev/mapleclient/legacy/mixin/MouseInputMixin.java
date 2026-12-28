package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyRawMouse;
import net.minecraft.client.MouseInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Raw mouse input: the movement that turns the player comes from the mouse itself instead of the system's pointer. */
@Mixin(MouseInput.class)
public abstract class MouseInputMixin {
    @Shadow public int x;
    @Shadow public int y;

    @Inject(method = "lockMouse()V", at = @At("TAIL"))
    private void maple$forget(CallbackInfo ci) { LegacyRawMouse.discard(); }

    @Inject(method = "updateMouse()V", at = @At("TAIL"))
    private void maple$raw(CallbackInfo ci) {
        if (!LegacyRawMouse.read(x, y)) return;
        x = LegacyRawMouse.x();
        y = LegacyRawMouse.y();
    }
}
