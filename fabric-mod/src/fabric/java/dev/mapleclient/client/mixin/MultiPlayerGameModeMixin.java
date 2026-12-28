package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.CombatHooks;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.PiercingWeapon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the Combo and Reach widgets about the player's own attacks. Observes only; the attack itself is untouched. */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Inject(method = "attack", at = @At("HEAD"), require = 0)
    private void maple$onAttack(Player player, Entity target, CallbackInfo ci) {
        CombatHooks.attacked(target);
    }

    @Inject(method = "piercingAttack", at = @At("HEAD"), require = 0)
    private void maple$onStab(PiercingWeapon weapon, CallbackInfo ci) {
        CombatHooks.stabbed();
    }
}
