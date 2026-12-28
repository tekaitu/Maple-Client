package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Toggle sprint and sneak: a toggled key counts as held. */
@Mixin(KeyBinding.class)
public abstract class KeyBindingMixin {
    @Inject(method = "isPressed()Z", at = @At("HEAD"), cancellable = true)
    private void maple$toggled(CallbackInfoReturnable<Boolean> cir) {
        if (LegacyMods.holds((KeyBinding) (Object) this)) cir.setReturnValue(true);
    }
}
