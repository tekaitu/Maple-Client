package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fog: how far away it begins and ends. It is a no-op while the module is off. The game sets the fog at the edge of the world first and
 * then, in places like the Nether, the thicker one of the place over it.
 */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Unique private float maple$start;
    @Unique private int maple$set;

    @Inject(method = "setupFog", at = @At("HEAD"), require = 0)
    private void maple$anew(CallbackInfo ci) { maple$set = 0; }

    @Redirect(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;fogStart(F)V"), require = 0)
    private void maple$waitForEnd(float start) { maple$start = start; }

    @Redirect(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;fogEnd(F)V"), require = 0)
    private void maple$thinFog(float end, Camera camera, int part) {
        float start = maple$start;
        int at = maple$set++ > 0 ? 0 : 2;
        float[] both = {start, end, start, end};
        // -1 is the sky.
        if (part != -1) PvpHooks.thinFog(camera, both);
        GlStateManager.fogStart(both[at]);
        GlStateManager.fogEnd(both[at + 1]);
    }
}
