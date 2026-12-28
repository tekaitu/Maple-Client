package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Fog: how far away it begins and ends. It is a no-op while the module is off. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    /** Arguments 3 to 6 are the start and end of the place's own fog, then of the fog at the edge of the loaded world. */
    @ModifyArgs(method = "setupFog", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/fog/FogRenderer;updateBuffer(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
    private void maple$thinFog(Args args, Camera camera, int chunks, DeltaTracker delta, float darken, ClientLevel level) {
        float[] fog = {args.get(3), args.get(4), args.get(5), args.get(6)};
        PvpHooks.thinFog(camera, fog);
        for (int i = 0; i < fog.length; i++) args.set(3 + i, fog[i]);
    }
}
