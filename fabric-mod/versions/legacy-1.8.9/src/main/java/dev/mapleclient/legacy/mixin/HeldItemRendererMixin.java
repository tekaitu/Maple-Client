package dev.mapleclient.legacy.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.item.HeldItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Low fire: moves the fire overlay down. */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
    @Inject(method = "renderFireOverlay(F)V", at = @At("HEAD"))
    private void maple$lower(float tickDelta, CallbackInfo ci) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(0f, -LegacyMods.fireOffset(), 0f);
    }

    @Inject(method = "renderFireOverlay(F)V", at = @At("RETURN"))
    private void maple$restore(float tickDelta, CallbackInfo ci) { GlStateManager.popMatrix(); }
}
