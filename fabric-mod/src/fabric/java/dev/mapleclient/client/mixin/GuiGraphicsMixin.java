package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Scrollable Tooltips: moves a tooltip that is taller than the screen. Shiny Potions: the colour behind a potion. */
@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsMixin {
    @Redirect(method = "renderTooltip", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;positionTooltip(IIIIII)Lorg/joml/Vector2ic;"))
    private Vector2ic maple$placeTooltip(ClientTooltipPositioner positioner, int screenWidth, int screenHeight, int x, int y, int width, int height) {
        return PvpHooks.placeTooltip(positioner.positionTooltip(screenWidth, screenHeight, x, y, width, height), width, height, screenHeight);
    }

    @Inject(method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V", at = @At("HEAD"), require = 0)
    private void maple$behindItem(LivingEntity owner, Level level, ItemStack stack, int x, int y, int seed, CallbackInfo ci) {
        PvpHooks.behindItem((GuiGraphics) (Object) this, stack, x, y);
    }
}
