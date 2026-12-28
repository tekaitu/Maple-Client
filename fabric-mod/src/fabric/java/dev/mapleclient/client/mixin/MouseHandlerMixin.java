package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Perspective: the mouse turns the camera instead of the player. Scrollable Tooltips: the wheel, which menus still get as well. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Redirect(method = "turnPlayer", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void maple$turn(LocalPlayer player, double yaw, double pitch) {
        if (!PvpHooks.turnCamera(yaw, pitch)) player.turn(yaw, pitch);
    }

    @Inject(method = "onScroll", at = @At("HEAD"), require = 0)
    private void maple$scroll(long window, double x, double y, CallbackInfo ci) { PvpHooks.scrollTooltip(y); }
}
