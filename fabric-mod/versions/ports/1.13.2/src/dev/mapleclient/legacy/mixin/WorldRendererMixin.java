package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.CameraView;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.util.shape.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Perspective: the game looks for visible chunks where the camera points. Block outline: its colour and width, filled sides, or none. Particles: leaves out what the player does not want to see. */
@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
    @Inject(method = "setupTerrain(Lnet/minecraft/entity/Entity;FLnet/minecraft/client/render/CameraView;IZ)V", at = @At("HEAD"))
    private void maple$beginCamera(Entity entity, float tickDelta, CameraView view, int frame, boolean spectator, CallbackInfo ci) { LegacyMods.beginCamera(); }

    @Inject(method = "setupTerrain(Lnet/minecraft/entity/Entity;FLnet/minecraft/client/render/CameraView;IZ)V", at = @At("RETURN"))
    private void maple$endCamera(Entity entity, float tickDelta, CameraView view, int frame, boolean spectator, CallbackInfo ci) { LegacyMods.endCamera(); }

    @Inject(method = "addParticle(Lnet/minecraft/particle/ParticleEffect;ZZDDDDDD)V", at = @At("HEAD"), cancellable = true)
    private void maple$particle(ParticleEffect kind, boolean always, boolean few, double x, double y, double z, double vx, double vy, double vz, CallbackInfo ci) {
        if (LegacyMods.hidesParticle(kind, x, y, z)) ci.cancel();
    }

    @Redirect(method = "drawBlockOutline", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/WorldRenderer;drawShapeOutline(Lnet/minecraft/util/shape/VoxelShape;DDDFFFF)V"))
    private void maple$drawOutline(VoxelShape shape, double x, double y, double z, float red, float green, float blue, float alpha) { LegacyMods.drawBlockOutline(shape, x, y, z, red, green, blue, alpha); }

    @ModifyArg(method = "drawBlockOutline", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;method_4455(F)V"))
    private float maple$outlineWidth(float vanilla) { return LegacyMods.blockOutlineWidth(vanilla); }
}
