package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.screen.ScreenHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Steady Inventory: the player's inventory stays in the middle while a potion works. The effects are still listed beside it. */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends HandledScreen {
    private InventoryScreenMixin(ScreenHandler handler) { super(handler); }

    @Inject(method = "applyStatusEffectOffset", at = @At("RETURN"))
    private void maple$stay(CallbackInfo ci) { x = LegacyMods.inventoryLeft(width, backgroundWidth, x); }
}
