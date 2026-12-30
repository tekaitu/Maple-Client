package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.entity.layers.AbstractArmorLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Enchantment Glint on armour. Hit Color: lets worn armour flash with its wearer, which the game does not do by itself. */
@Mixin(AbstractArmorLayer.class)
public abstract class ArmorLayerMixin {
    @Inject(method = "colorsOnDamage", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$flash(CallbackInfoReturnable<Boolean> cir) { if (PvpHooks.hitColorOn()) cir.setReturnValue(true); }

    @Inject(method = "renderFoil", at = @At("HEAD"), cancellable = true, require = 0)
    private static void maple$hideGlint(CallbackInfo ci) { if (PvpHooks.glintHidden()) ci.cancel(); }

    /** The second colour is the shine's own; the game draws it on armour at 76% of its brightness. */
    @ModifyArgs(method = "renderFoil", require = 0,
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;color4f(FFFF)V", ordinal = 1))
    private static void maple$glintColor(Args args) {
        if (!PvpHooks.glintColored()) return;
        int rgb = PvpHooks.glintColor();
        for (int i = 0; i < 3; i++) args.set(i, (rgb >> 16 - 8 * i & 255) / 255f * 0.76f);
    }
}
