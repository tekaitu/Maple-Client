package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import dev.mapleclient.legacy.mod.LegacySkinLayers;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 3D Skin Layers: a player's outer skin layer stands out from the body. */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {
    @Shadow public abstract PlayerEntityModel getModel();
    @Shadow protected abstract Identifier getTexture(AbstractClientPlayerEntity player);

    @Inject(method = "render(Lnet/minecraft/client/network/AbstractClientPlayerEntity;DDDFF)V", at = @At("HEAD"))
    private void maple$raise(AbstractClientPlayerEntity player, double x, double y, double z, float yaw, float tickDelta, CallbackInfo ci) {
        if (LegacyMods.raisesSkin(x * x + y * y + z * z)) LegacySkinLayers.raise(player, getTexture(player), getModel(), "slim".equals(player.getModel()));
    }

    @Inject(method = {"renderRightArm", "renderLeftArm"}, at = @At("HEAD"))
    private void maple$raiseSleeve(AbstractClientPlayerEntity player, CallbackInfo ci) {
        if (LegacyMods.raisesOwnSleeve()) LegacySkinLayers.raise(player, getTexture(player), getModel(), "slim".equals(player.getModel()));
    }

    @Inject(method = {"render(Lnet/minecraft/client/network/AbstractClientPlayerEntity;DDDFF)V", "renderRightArm", "renderLeftArm"}, at = @At("RETURN"))
    private void maple$restore(CallbackInfo ci) { LegacySkinLayers.restore(getModel()); }
}
