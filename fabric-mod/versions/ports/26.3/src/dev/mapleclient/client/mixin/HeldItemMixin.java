package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Classic PvP: the game lowers the item as far as the attack cooldown has left. */
@Mixin(FirstPersonHandsAndItems.class)
public abstract class HeldItemMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getItemSwapScale(F)F"), require = 0)
    private float maple$steady(LocalPlayer player, float partialTick) { return PvpHooks.steadyItem() ? 1 : player.getItemSwapScale(partialTick); }
}
