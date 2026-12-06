package dev.cirrus.client.mixin;

import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TEMPORARY diagnostic: which part of the armour Redirect fails to resolve (method name, regex name, or the FIELD point). */
@Mixin(EquipmentLayerRenderer.class)
public abstract class EquipmentProbeMixin {
    @Inject(method = "renderLayers", at = @At("HEAD"), require = 0, expect = 1)
    private void maple$probeName(CallbackInfo ci) {
    }

    @Inject(method = "/^renderLayers$/", at = @At("HEAD"), require = 0, expect = 1)
    private void maple$probeRegex(CallbackInfo ci) {
    }

    @Inject(method = "renderLayers", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/texture/OverlayTexture;NO_OVERLAY:I", opcode = Opcodes.GETSTATIC), require = 0, expect = 1)
    private void maple$probeField(CallbackInfo ci) {
    }
}
