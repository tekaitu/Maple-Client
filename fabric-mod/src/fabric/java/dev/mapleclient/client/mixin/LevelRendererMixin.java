package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.state.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Block outline: its colour and width, filled sides, or none at all. It is a no-op while the module is off. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    private static final String LINES = "Lnet/minecraft/client/renderer/LevelRenderer;renderHitOutline(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;DDDLnet/minecraft/client/renderer/state/BlockOutlineRenderState;IF)V";

    // The first question about contrast comes right after the game has decided to draw an outline in this pass.
    @Inject(method = "renderBlockOutline", cancellable = true, require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/BlockOutlineRenderState;highContrast()Z", ordinal = 0))
    private void maple$fillBlock(MultiBufferSource.BufferSource buffers, PoseStack pose, boolean translucent, LevelRenderState level, CallbackInfo ci) {
        PvpHooks.fillBlock(buffers, pose, level);
        if (PvpHooks.blockOutlineHidden()) ci.cancel();
    }

    // The first call draws the dark backing of the high contrast outline, the second one the lines themselves.
    @ModifyArg(method = "renderBlockOutline", at = @At(value = "INVOKE", target = LINES, ordinal = 1), index = 6, require = 0)
    private int maple$outlineColor(int vanilla) { return PvpHooks.blockOutlineColor(vanilla); }

    @ModifyArg(method = "renderBlockOutline", at = @At(value = "INVOKE", target = LINES, ordinal = 1), index = 7, require = 0)
    private float maple$outlineWidth(float vanilla) { return PvpHooks.blockOutlineWidth(vanilla); }
}
