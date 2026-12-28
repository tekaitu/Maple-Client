package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shiny Potions: the shine that potions had until 1.19.4. The game asks this only to draw an item. */
@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    @Inject(method = "hasFoil", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$potionShines(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && PvpHooks.potionShines((ItemStack) (Object) this)) cir.setReturnValue(true);
    }
}
