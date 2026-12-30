package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/** Toggle Sprint: the game has no options for this before 1.15, so one press counts as held until the next. */
@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin {
    @Shadow @Final private static Map<InputConstants.Key, KeyMapping> MAP;
    @Shadow private boolean isDown;

    /** The game tells it again and again while a key is held; only the first time is a press. */
    @Inject(method = "set", at = @At("HEAD"), require = 0)
    private static void maple$press(InputConstants.Key key, boolean down, CallbackInfo ci) {
        KeyMapping pressed = down ? MAP.get(key) : null;
        if (pressed != null && !((KeyMappingMixin) (Object) pressed).isDown) PvpHooks.keyPressed(pressed);
    }

    @Inject(method = "isDown", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$held(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && PvpHooks.keyHeld((KeyMapping) (Object) this)) cir.setReturnValue(true);
    }
}
