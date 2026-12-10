package dev.cirrus.client.mixin;

import dev.cirrus.client.mod.PvpHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Draws the local player's own nametag while they look at themselves in third person, so a verified Maple player can see
 * their own leaf. Vanilla never names the camera entity. Purely local and cosmetic: it only turns a "no" into a "yes" for the local
 * player, never for anyone else, and only while the Nametag module and its "Show my own nametag" option are on (both are on by default).
 */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/Avatar;D)Z", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$ownNametag(Avatar avatar, double distanceSq, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) return;
        Minecraft mc = Minecraft.getInstance();
        if (avatar != mc.player || mc.options.hideGui || mc.options.getCameraType().isFirstPerson()) return;
        if (PvpHooks.showOwnNametag()) cir.setReturnValue(true);
    }
}
