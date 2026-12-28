package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.CameraView;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Perspective: the game looks for visible chunks where the camera points. */
@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
    @Inject(method = "setupTerrain(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/render/CameraView;IZ)V", at = @At("HEAD"))
    private void maple$beginCamera(Entity entity, double tickDelta, CameraView view, int frame, boolean spectator, CallbackInfo ci) { LegacyMods.beginCamera(); }

    @Inject(method = "setupTerrain(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/render/CameraView;IZ)V", at = @At("RETURN"))
    private void maple$endCamera(Entity entity, double tickDelta, CameraView view, int frame, boolean spectator, CallbackInfo ci) { LegacyMods.endCamera(); }
}
