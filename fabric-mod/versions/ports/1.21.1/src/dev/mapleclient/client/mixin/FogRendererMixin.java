package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fog: how far away it begins and ends. It is a no-op while the module is off. A place has either its own fog or that of the world's edge. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Inject(method = "setupFog", at = @At("RETURN"), require = 0)
    private static void maple$thinFog(Camera camera, FogRenderer.FogMode mode, float distance, boolean thick, float partialTick, CallbackInfo ci) {
        if (mode != FogRenderer.FogMode.FOG_TERRAIN) return;
        int at = thick ? 0 : 2;
        float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
        float[] both = {start, end, start, end};
        PvpHooks.thinFog(camera, both);
        if (both[at] != start) RenderSystem.setShaderFogStart(both[at]);
        if (both[at + 1] != end) RenderSystem.setShaderFogEnd(both[at + 1]);
    }
}
