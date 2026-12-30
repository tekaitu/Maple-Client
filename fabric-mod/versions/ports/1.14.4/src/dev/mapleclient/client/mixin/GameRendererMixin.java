package dev.mapleclient.client.mixin;

import dev.mapleclient.client.compat.Matrix4f;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.lwjgl.opengl.GL11;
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
    // not on this release

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$zoomFov(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue((double) PvpHooks.applyZoom(cir.getReturnValue().floatValue()));
    }

    // The first rotation is the tilt of dying, the second and last turn towards the hit and back. The third is the shake.
    @ModifyArg(method = "bobHurt", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;rotatef(FFFF)V", ordinal = 2), index = 0, require = 0)
    private float maple$hurtTilt(float vanilla) { return PvpHooks.hurtTilt(vanilla); }

    @Shadow private void bobView(float partialTick) { throw new AssertionError(); }

    @Redirect(method = "setupCamera", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(F)V"), require = 0)
    private void maple$swayWorld(GameRenderer game, float partialTick) { if (PvpHooks.worldSways()) bobView(partialTick); }

    @Redirect(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(F)V"), require = 0)
    private void maple$swayHand(GameRenderer game, float partialTick) { if (PvpHooks.handSways()) bobView(partialTick); }

    @Shadow @Final private Camera mainCamera;

    /** Waypoints: where the world's points are on the screen. */
    @Inject(method = "setupCamera", at = @At("TAIL"), require = 0)
    private void maple$worldProjection(CallbackInfo ci) {
        Matrix4f projection = Matrix4f.ofCard(GL11.GL_PROJECTION_MATRIX);
        // The view sways and tilts in the other matrix here.
        projection.multiply(Matrix4f.ofCard(GL11.GL_MODELVIEW_MATRIX));
        PvpHooks.worldProjection(projection, mainCamera);
    }

    /** Motion Blur and Colour Saturation: the world and the hand are drawn, the HUD is not. */
    @Inject(method = "render", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V", shift = At.Shift.AFTER))
    private void maple$saturate(CallbackInfo ci) {
        PvpHooks.blurMotion();
        PvpHooks.saturate();
    }
}
