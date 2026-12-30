package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import net.minecraft.entity.player.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Perspective: the mouse turns the camera instead of the player. Scrollable Tooltips: the wheel, which menus still get. */
@Mixin(Mouse.class)
public abstract class MouseMixin {
    @Shadow @Final private MinecraftClient client;

    @Redirect(method = "updateMouse", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/ClientPlayerEntity;increaseTransforms(DD)V"))
    private void maple$turn(ClientPlayerEntity player, double yaw, double pitch) {
        if (!LegacyMods.turnCamera((float) yaw, (float) pitch)) player.increaseTransforms(yaw, pitch);
    }

    @Inject(method = "onMouseScroll", at = @At("HEAD"))
    private void maple$scroll(long window, double x, double y, CallbackInfo ci) {
        if (window == client.window.getHandle() && client.currentScreen != null) LegacyMods.scrollTooltip((int) Math.round(y * 120));
    }
}
