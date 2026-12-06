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
    @Inject(method = "renderLayers", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/texture/OverlayTexture;NO_OVERLAY:I"), require = 0, expect = 1)
    private void maple$probeFieldNoOpcode(CallbackInfo ci) {
    }

    @Inject(method = "renderLayers", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/texture/OverlayTexture;NO_OVERLAY"), require = 0, expect = 1)
    private void maple$probeFieldNoDesc(CallbackInfo ci) {
    }

    @Inject(method = "renderLayers", at = @At(value = "FIELD", target = "NO_OVERLAY"), require = 0, expect = 1)
    private void maple$probeFieldNameOnly(CallbackInfo ci) {
    }

    @Inject(method = "renderLayers", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel"), require = 0, expect = 1)
    private void maple$probeInvoke(CallbackInfo ci) {
    }
}
