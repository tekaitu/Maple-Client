package dev.mapleclient.client.compat;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;

/** What is in a potion. Up to 1.20.4 that is written in the item's tag. */
public final class PotionStacks {
    private PotionStacks() { }

    /** Potions of every kind and tipped arrows, as long as they do something. */
    public static boolean works(ItemStack stack) {
        return stack.hasTag() && (stack.getItem() instanceof PotionItem || stack.getItem() instanceof TippedArrowItem) && !PotionUtils.getMobEffects(stack).isEmpty();
    }

    public static int color(ItemStack stack) { return PotionUtils.getColor(stack); }

    public static boolean heals(ItemStack stack) {
        if (!stack.hasTag() || !(stack.getItem() instanceof PotionItem)) return false;
        var potion = PotionUtils.getPotion(stack);
        return potion == Potions.HEALING || potion == Potions.STRONG_HEALING;
    }

    public static ItemStack healing() { return PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), Potions.STRONG_HEALING); }
}
