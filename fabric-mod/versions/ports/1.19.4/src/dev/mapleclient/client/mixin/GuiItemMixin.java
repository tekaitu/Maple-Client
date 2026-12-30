package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.compat.GuiGraphics;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shiny Potions: the colour behind a potion in the interface. */
@Mixin(ItemRenderer.class)
public abstract class GuiItemMixin {
    @Inject(method = "tryRenderGuiItem(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V", at = @At("HEAD"), require = 0)
    private void maple$behindItem(PoseStack pose, LivingEntity owner, Level level, ItemStack stack, int x, int y, int seed, int depth, CallbackInfo ci) {
        GuiGraphics graphics = GuiGraphics.of(pose);
        PvpHooks.behindItem(graphics, stack, x, y);
        graphics.flush();
    }
}
