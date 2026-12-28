package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.BakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Enchantment Glint on items, in hands, menus and the world. */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @Inject(method = "renderGlint", at = @At("HEAD"), cancellable = true)
    private void maple$hideGlint(BakedModel model, CallbackInfo ci) { if (LegacyMods.glintHidden()) ci.cancel(); }

    @ModifyConstant(method = "renderGlint", constant = @Constant(intValue = 0xFF8040CC))
    private int maple$glintColor(int vanilla) { return LegacyMods.glintColor(vanilla); }
}
