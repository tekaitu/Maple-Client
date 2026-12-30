package dev.mapleclient.client.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.mapleclient.client.render.HitFlash;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hit Color: hands out Maple's flash picture while a colour is chosen. */
@Mixin(OverlayTexture.class)
public class HitFlashMixin {
    @Inject(method = "getTextureView", at = @At("RETURN"), cancellable = true)
    private void maple$color(CallbackInfoReturnable<GpuTextureView> cir) { cir.setReturnValue(HitFlash.picture(cir.getReturnValue())); }
}
