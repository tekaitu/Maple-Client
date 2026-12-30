package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom, which narrows the world's field of view but not the hand's; Perspective's camera; Hurt Camera; and Calm View. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "transformCamera(F)V", at = @At("HEAD"))
    private void maple$beginCamera(float tickDelta, CallbackInfo ci) { LegacyMods.beginCamera(); }

    @Inject(method = "transformCamera(F)V", at = @At("RETURN"))
    private void maple$endCamera(float tickDelta, CallbackInfo ci) { LegacyMods.endCamera(); }

    @Shadow private void bobView(float tickDelta) { throw new AssertionError(); }

    @Redirect(method = "setupCamera(F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;bobView(F)V"))
    private void maple$swayWorld(GameRenderer game, float tickDelta) { if (LegacyMods.worldSways()) bobView(tickDelta); }

    @Redirect(method = "renderHand(F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;bobView(F)V"))
    private void maple$swayHand(GameRenderer game, float tickDelta) { if (LegacyMods.handSways()) bobView(tickDelta); }

    // The first rotation is the tilt of dying, the second and last turn towards the hit and back. The third is the shake.
    @ModifyArg(method = "bobViewWhenHurt(F)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;rotate(FFFF)V", ordinal = 2), index = 0)
    private float maple$hurtTilt(float vanilla) { return LegacyMods.hurtTilt(vanilla); }

    /** Motion Blur and Colour Saturation: the world and the hand are drawn, the HUD is not. */
    @Inject(method = "render(FJZ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/WorldRenderer;drawEntityOutlineFramebuffer()V", shift = At.Shift.AFTER))
    private void maple$saturate(float tickDelta, long time, boolean world, CallbackInfo ci) {
        LegacyMods.blurMotion();
        LegacyMods.saturate(tickDelta);
    }

    @Inject(method = "method_3178(FJ)V", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V", args = "ldc=hand"))
    private void maple$worldDrawn(float tickDelta, long time, CallbackInfo ci) { LegacyMods.worldDrawn(tickDelta); }

    @ModifyConstant(method = "getFov(FZ)D", constant = @Constant(doubleValue = 60))
    private double maple$underwaterFov(double vanilla) { return LegacyMods.underwaterFov((float) vanilla); }

    @Inject(method = "getFov(FZ)D", at = @At("RETURN"), cancellable = true)
    private void maple$zoom(float tickDelta, boolean world, CallbackInfoReturnable<Double> cir) {
        if (!world) return;
        float fov = (float) cir.getReturnValueD(), zoomed = LegacyMods.zoom(fov);
        if (zoomed != fov) cir.setReturnValue((double) zoomed);
    }
}
