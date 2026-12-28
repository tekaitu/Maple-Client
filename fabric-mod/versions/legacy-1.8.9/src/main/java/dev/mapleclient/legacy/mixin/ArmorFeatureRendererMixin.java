package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hit colour: lets worn armour flash with its wearer, which this version of the game does not do by itself. */
@Mixin(ArmorFeatureRenderer.class)
public abstract class ArmorFeatureRendererMixin {
    @Inject(method = "combineTextures()Z", at = @At("HEAD"), cancellable = true)
    private void maple$flash(CallbackInfoReturnable<Boolean> cir) { if (LegacyMods.hitColorOn()) cir.setReturnValue(true); }
}
