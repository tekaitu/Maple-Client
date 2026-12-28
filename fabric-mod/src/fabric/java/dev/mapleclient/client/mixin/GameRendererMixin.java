package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom changes the field of view the camera uses, and Hurt Camera the tilt after damage; Calm View keeps the world or the hand from swaying. All are no-ops while they are off. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow @Final private CrossFrameResourcePool resourcePool;

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$zoomFov(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(PvpHooks.applyZoom(cir.getReturnValue()));
    }

    // The first rotation is the tilt of dying, the second and last turn towards the hit and back. The third is the shake.
    @ModifyArg(method = "bobHurt", at = @At(value = "INVOKE", target = "Lcom/mojang/math/Axis;rotationDegrees(F)Lorg/joml/Quaternionf;", ordinal = 2), index = 0, require = 0)
    private float maple$hurtTilt(float vanilla) { return PvpHooks.hurtTilt(vanilla); }

    @Shadow private void bobView(PoseStack pose, float partialTick) { throw new AssertionError(); }

    @Redirect(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"), require = 0)
    private void maple$swayWorld(GameRenderer game, PoseStack pose, float partialTick) { if (PvpHooks.worldSways()) bobView(pose, partialTick); }

    @Redirect(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"), require = 0)
    private void maple$swayHand(GameRenderer game, PoseStack pose, float partialTick) { if (PvpHooks.handSways()) bobView(pose, partialTick); }

    @Shadow @Final private Camera mainCamera;

    /** Waypoints: where the world's points are on the screen. */
    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/PerspectiveProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"), require = 0)
    private org.joml.Matrix4f maple$worldProjection(org.joml.Matrix4f projection) { return PvpHooks.worldProjection(projection, mainCamera); }

    /** Motion Blur and Colour Saturation: the world and the hand are drawn, the HUD is not. */
    @Inject(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V", shift = At.Shift.AFTER))
    private void maple$saturate(CallbackInfo ci) {
        PvpHooks.blurMotion();
        PvpHooks.saturate(resourcePool);
    }
}
