package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.StuckInBodyLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Less Clutter: arrows and bee stingers in players are left out. */
@Mixin(StuckInBodyLayer.class)
public abstract class StuckInBodyLayerMixin {
    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$hideStuckArrows(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState player, float yaw, float pitch, CallbackInfo ci) {
        if (PvpHooks.hidesStuckArrows()) ci.cancel();
    }
}
