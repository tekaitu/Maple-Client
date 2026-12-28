package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.CameraView;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Box;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Perspective: the game looks for visible chunks where the camera points. Block outline: its colour and width, filled sides, or none. Particles: leaves out what the player does not want to see. */
@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
    @Inject(method = "setupTerrain(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/render/CameraView;IZ)V", at = @At("HEAD"))
    private void maple$beginCamera(Entity entity, double tickDelta, CameraView view, int frame, boolean spectator, CallbackInfo ci) { LegacyMods.beginCamera(); }

    @Inject(method = "setupTerrain(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/render/CameraView;IZ)V", at = @At("RETURN"))
    private void maple$endCamera(Entity entity, double tickDelta, CameraView view, int frame, boolean spectator, CallbackInfo ci) { LegacyMods.endCamera(); }

    @Inject(method = "addParticle(IZDDDDDD[I)V", at = @At("HEAD"), cancellable = true)
    private void maple$particle(int kind, boolean always, double x, double y, double z, double vx, double vy, double vz, int[] extra, CallbackInfo ci) {
        if (LegacyMods.hidesParticle(kind, x, y, z)) ci.cancel();
    }

    @Redirect(method = "drawBlockOutline", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/WorldRenderer;drawBox(Lnet/minecraft/util/math/Box;)V"))
    private void maple$drawOutline(Box box) { LegacyMods.drawBlockOutline(box); }

    @ModifyArgs(method = "drawBlockOutline", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;color(FFFF)V"))
    private void maple$outlineColor(Args args) { for (int i = 0; i < 4; i++) args.set(i, LegacyMods.blockOutlineColor(i, args.<Float>get(i))); }

    @ModifyArg(method = "drawBlockOutline", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glLineWidth(F)V", remap = false))
    private float maple$outlineWidth(float vanilla) { return LegacyMods.blockOutlineWidth(vanilla); }
}
