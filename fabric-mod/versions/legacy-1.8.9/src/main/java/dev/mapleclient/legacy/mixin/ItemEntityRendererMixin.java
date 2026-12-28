package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Item Physics: dropped items lie on the ground. */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {
    /** How many items a stack is drawn as. */
    @Shadow private int method_10222(ItemStack stack) { throw new AssertionError(); }

    /** This places the item and returns how many to draw. */
    @Inject(method = "method_10221", at = @At("HEAD"), cancellable = true)
    private void maple$lay(ItemEntity item, double x, double y, double z, float tickDelta, BakedModel model, CallbackInfoReturnable<Integer> cir) {
        if (!LegacyMods.itemsLie() || item.getItemStack().getItem() == null) return;
        int count = method_10222(item.getItemStack());
        LegacyMods.layItem(item, x, y, z, model, count);
        cir.setReturnValue(count);
    }
}
