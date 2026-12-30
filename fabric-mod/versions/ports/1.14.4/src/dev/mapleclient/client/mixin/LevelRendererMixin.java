package dev.mapleclient.client.mixin;

import dev.mapleclient.client.compat.MultiBufferSource;
import dev.mapleclient.client.compat.PoseStack;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Block outline: its colour and width, filled sides, or none at all. It is a no-op while the module is off. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Inject(method = "renderHitOutline", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$outline(Camera camera, HitResult hit, int part, CallbackInfo ci) {
        if (part == 0) PvpHooks.fillBlock(MultiBufferSource.shared(), new PoseStack(), camera);
        if (PvpHooks.blockOutlineHidden()) ci.cancel();
    }

    @ModifyArg(method = "renderHitOutline", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;lineWidth(F)V"), require = 0)
    private float maple$outlineWidth(float vanilla) { return PvpHooks.blockOutlineWidth(vanilla); }

    @ModifyArgs(method = "renderHitOutline", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/LevelRenderer;renderShape(Lnet/minecraft/world/phys/shapes/VoxelShape;DDDFFFF)V"))
    private void maple$outlineColor(Args args) {
        int vanilla = Math.round(args.<Float>get(7) * 255) << 24, argb = PvpHooks.blockOutlineColor(vanilla);
        if (argb == vanilla) return;
        args.set(4, (argb >> 16 & 255) / 255f);
        args.set(5, (argb >> 8 & 255) / 255f);
        args.set(6, (argb & 255) / 255f);
        args.set(7, (argb >>> 24) / 255f);
    }
}
