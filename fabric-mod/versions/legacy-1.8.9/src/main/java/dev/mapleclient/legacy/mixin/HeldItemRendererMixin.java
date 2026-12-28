package dev.mapleclient.legacy.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Low fire: moves the fire overlay down. Classic PvP: how the held item moves. */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
    @Shadow @Final private MinecraftClient client;
    @Shadow private ItemStack mainHand;
    @Shadow private int selectedSlot;
    @Unique private float maple$tickDelta;

    @Inject(method = "renderArmHoldingItem(F)V", at = @At("HEAD"))
    private void maple$frame(float tickDelta, CallbackInfo ci) { maple$tickDelta = tickDelta; }

    /** The game passes no swing while the item is used. */
    @ModifyArg(method = "renderArmHoldingItem(F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/item/HeldItemRenderer;applyEquipAndSwingOffset(FF)V"), index = 1)
    private float maple$swing(float swing) {
        return swing == 0 && LegacyMods.swingsWhileUsing() ? client.player.getHandSwingProgress(maple$tickDelta) : swing;
    }

    /** The game lowers the item whenever anything about it changes, such as its durability after a hit. */
    @Redirect(method = "updateHeldItems()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;equalsAllClient(Lnet/minecraft/item/ItemStack;)Z"))
    private boolean maple$steady(ItemStack shown, ItemStack held) {
        if (shown.equalsAllClient(held)) return true;
        if (!LegacyMods.steadyItem() || shown.getItem() != held.getItem() || !held.isDamageable() || selectedSlot != client.player.inventory.selectedSlot) return false;
        mainHand = held;
        return true;
    }

    @Inject(method = "renderFireOverlay(F)V", at = @At("HEAD"))
    private void maple$lower(float tickDelta, CallbackInfo ci) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(0f, -LegacyMods.fireOffset(), 0f);
    }

    @Inject(method = "renderFireOverlay(F)V", at = @At("RETURN"))
    private void maple$restore(float tickDelta, CallbackInfo ci) { GlStateManager.popMatrix(); }
}
