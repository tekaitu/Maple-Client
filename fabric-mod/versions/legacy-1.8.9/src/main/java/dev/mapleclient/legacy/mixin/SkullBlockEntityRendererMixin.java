package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.block.entity.SkullBlockEntity;
import net.minecraft.client.render.block.entity.SkullBlockEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Less Clutter: placed heads are left out. Heads that are worn or held use the renderer's other method. */
@Mixin(SkullBlockEntityRenderer.class)
public abstract class SkullBlockEntityRendererMixin {
    @Inject(method = "render(Lnet/minecraft/block/entity/SkullBlockEntity;DDDFI)V", at = @At("HEAD"), cancellable = true)
    private void maple$hide(SkullBlockEntity head, double x, double y, double z, float tickDelta, int damage, CallbackInfo ci) {
        if (LegacyMods.hidesHeads()) ci.cancel();
    }
}
