package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.item.ItemStack;
import net.minecraft.item.PotionItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shiny Potions: takes the shine away when asked. The game asks this only to draw an item. */
@Mixin(PotionItem.class)
public abstract class PotionItemMixin {
    @Inject(method = "hasEnchantmentGlint", at = @At("HEAD"), cancellable = true)
    private void maple$dull(ItemStack stack, CallbackInfoReturnable<Boolean> cir) { if (LegacyMods.dullPotion(stack)) cir.setReturnValue(false); }
}
