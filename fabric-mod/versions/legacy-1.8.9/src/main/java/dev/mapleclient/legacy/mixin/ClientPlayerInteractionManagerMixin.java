package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.hud.LegacyHud;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells the Combo, Reach and Cooldowns widgets what the player does. Observes only; attacks and items are untouched. */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
    @Inject(method = "attackEntity", at = @At("HEAD"))
    private void maple$onAttack(PlayerEntity player, Entity target, CallbackInfo ci) { LegacyHud.attacked(target); }

    /** The result is true only when the item was used, which leaves out creative mode, where this version throws no pearls. */
    @Inject(method = "interactItem", at = @At("RETURN"))
    private void maple$onUse(PlayerEntity player, World world, ItemStack stack, CallbackInfoReturnable<Boolean> ci) {
        if (ci.getReturnValue() && stack.getItem() == Items.ENDER_PEARL) LegacyHud.pearlThrown();
    }
}
