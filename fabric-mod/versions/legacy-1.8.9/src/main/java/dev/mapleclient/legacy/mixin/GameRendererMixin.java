package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.entity.player.ClientPlayerEntity;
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

/** Zoom, which narrows the world's field of view but not the hand's; Fullbright; Perspective's camera; Fog; Hurt Camera; and Calm View. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "transformCamera(F)V", at = @At("HEAD"))
    private void maple$beginCamera(float tickDelta, CallbackInfo ci) { LegacyMods.beginCamera(); }

    @Inject(method = "transformCamera(F)V", at = @At("RETURN"))
    private void maple$endCamera(float tickDelta, CallbackInfo ci) { LegacyMods.endCamera(); }

    @Redirect(method = "render(FJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/ClientPlayerEntity;increaseTransforms(FF)V"))
    private void maple$turn(ClientPlayerEntity player, float yaw, float pitch) {
        if (!LegacyMods.turnCamera(yaw, pitch)) player.increaseTransforms(yaw, pitch);
    }

    @Shadow private void bobView(float tickDelta) { throw new AssertionError(); }

    @Redirect(method = "setupCamera(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;bobView(F)V"))
    private void maple$swayWorld(GameRenderer game, float tickDelta) { if (LegacyMods.worldSways()) bobView(tickDelta); }

    @Redirect(method = "renderHand(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;bobView(F)V"))
    private void maple$swayHand(GameRenderer game, float tickDelta) { if (LegacyMods.handSways()) bobView(tickDelta); }

    @Redirect(method = "updateLightmap(F)V", at = @At(value = "FIELD", target = "Lnet/minecraft/client/option/GameOptions;gamma:F"))
    private float maple$brightness(GameOptions options) { return LegacyMods.brightness(options.gamma); }

    // The game sets linear fog in five places: blindness for the sky and the world, the sky, the world, and thick fog as in the Nether.
    @ModifyArg(method = "renderFog(IF)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;fogStart(F)V", ordinal = 3))
    private float maple$fogStart(float vanilla) { return LegacyMods.fogStart(vanilla, 0.75f, false); }

    @ModifyArg(method = "renderFog(IF)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;fogEnd(F)V", ordinal = 3))
    private float maple$fogEnd(float vanilla) { return LegacyMods.fogEnd(vanilla, false); }

    @ModifyArg(method = "renderFog(IF)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;fogStart(F)V", ordinal = 4))
    private float maple$thickFogStart(float vanilla) { return LegacyMods.fogStart(vanilla, 0.05f, true); }

    @ModifyArg(method = "renderFog(IF)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;fogEnd(F)V", ordinal = 4))
    private float maple$thickFogEnd(float vanilla) { return LegacyMods.fogEnd(vanilla, true); }

    // The first rotation is the tilt of dying, the second and last turn towards the hit and back. The third is the shake.
    @ModifyArg(method = "bobViewWhenHurt(F)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;rotate(FFFF)V", ordinal = 2), index = 0)
    private float maple$hurtTilt(float vanilla) { return LegacyMods.hurtTilt(vanilla); }

    /** Motion Blur and Colour Saturation: the world and the hand are drawn, the HUD is not. */
    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/WorldRenderer;drawEntityOutlineFramebuffer()V", shift = At.Shift.AFTER))
    private void maple$saturate(float tickDelta, long time, CallbackInfo ci) {
        LegacyMods.blurMotion();
        LegacyMods.saturate(tickDelta);
    }

    @Inject(method = "renderWorld(IFJ)V", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V", args = "ldc=hand"))
    private void maple$worldDrawn(int pass, float tickDelta, long time, CallbackInfo ci) { LegacyMods.worldDrawn(tickDelta); }

    @ModifyConstant(method = "getFov(FZ)F", constant = @Constant(floatValue = 60f))
    private float maple$underwaterFov(float vanilla) { return LegacyMods.underwaterFov(vanilla); }

    @Inject(method = "getFov(FZ)F", at = @At("RETURN"), cancellable = true)
    private void maple$zoom(float tickDelta, boolean world, CallbackInfoReturnable<Float> cir) {
        if (!world) return;
        float fov = cir.getReturnValueF(), zoomed = LegacyMods.zoom(fov);
        if (zoomed != fov) cir.setReturnValue(zoomed);
    }
}
