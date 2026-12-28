package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Enchantment Glint on armour. Hit colour: lets worn armour flash with its wearer, which this version of the game does not do by itself. */
@Mixin(ArmorFeatureRenderer.class)
public abstract class ArmorFeatureRendererMixin {
    @Inject(method = "combineTextures()Z", at = @At("HEAD"), cancellable = true)
    private void maple$flash(CallbackInfoReturnable<Boolean> cir) { if (LegacyMods.hitColorOn()) cir.setReturnValue(true); }

    @Inject(method = "renderGlint", at = @At("HEAD"), cancellable = true)
    private void maple$hideGlint(CallbackInfo ci) { if (LegacyMods.glintHidden()) ci.cancel(); }

    /** The second colour is the shine's own; the game draws it on armour at 76% of its brightness. */
    @ModifyArgs(method = "renderGlint", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;color(FFFF)V", ordinal = 1))
    private void maple$glintColor(Args args) {
        int rgb = LegacyMods.glintColor(-1);
        if (rgb == -1) return;
        for (int i = 0; i < 3; i++) args.set(i, (rgb >> 16 - 8 * i & 255) / 255f * 0.76f);
    }
}
