package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.hud.LegacyHud;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the Combo and Reach widgets about the player's own attacks. Observes only; the attack itself is untouched. */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
    @Inject(method = "attackEntity", at = @At("HEAD"))
    private void maple$onAttack(PlayerEntity player, Entity target, CallbackInfo ci) { LegacyHud.attacked(target); }
}
