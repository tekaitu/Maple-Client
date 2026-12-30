package dev.mapleclient.client.mixin;

import dev.mapleclient.client.glyph.Nametags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nametag: the player's own name in third person. Up to 1.21.8 one method decides it for everything alive. */
@Mixin(LivingEntityRenderer.class)
public abstract class OwnNametagMixin {
    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$ownNametag(LivingEntity entity, double distanceSq, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) return;
        Minecraft mc = Minecraft.getInstance();
        if (entity != mc.player || mc.options.hideGui || mc.options.getCameraType().isFirstPerson()) return;
        if (Nametags.showsOwn(mc.player)) cir.setReturnValue(true);
    }
}
