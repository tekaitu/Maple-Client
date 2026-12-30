package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogParameters;
import net.minecraft.client.renderer.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fog: how far away it begins and ends. It is a no-op while the module is off. In 1.21.5 a place has either its own fog or that of the world's edge. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Inject(method = "setupFog", at = @At("RETURN"), cancellable = true, require = 0)
    private static void maple$thinFog(Camera camera, FogRenderer.FogMode mode, Vector4f color, float distance, boolean thick, float partialTick, CallbackInfoReturnable<FogParameters> cir) {
        FogParameters fog = cir.getReturnValue();
        if (mode != FogRenderer.FogMode.FOG_TERRAIN || fog == FogParameters.NO_FOG) return;
        int at = thick ? 0 : 2;
        float[] both = {fog.start(), fog.end(), fog.start(), fog.end()};
        PvpHooks.thinFog(camera, both);
        if (both[at] != fog.start() || both[at + 1] != fog.end())
            cir.setReturnValue(new FogParameters(both[at], both[at + 1], fog.shape(), fog.red(), fog.green(), fog.blue(), fog.alpha()));
    }
}
