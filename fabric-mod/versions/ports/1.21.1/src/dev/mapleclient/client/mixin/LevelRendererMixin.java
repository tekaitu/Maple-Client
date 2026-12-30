package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.LineWidth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Block outline: its colour and width, filled sides, or none at all. It is a no-op while the module is off. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @WrapOperation(method = "renderLevel", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/LevelRenderer;renderHitOutline(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/entity/Entity;DDDLnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"))
    private void maple$outline(LevelRenderer level, PoseStack pose, VertexConsumer lines, Entity viewer, double x, double y, double z, BlockPos block, BlockState state, Operation<Void> draw) {
        float width = PvpHooks.blockOutlineWidth(0);
        if (width == 0 && !PvpHooks.blockOutlineHidden()) { draw.call(level, pose, lines, viewer, x, y, z, block, state); return; }
        Minecraft mc = Minecraft.getInstance();
        var buffers = mc.renderBuffers().bufferSource();
        // Drawing the sides closes the game's own batch of lines, so the outline gets a new one.
        PvpHooks.fillBlock(buffers, pose, mc.gameRenderer.getMainCamera());
        if (PvpHooks.blockOutlineHidden()) return;
        LineWidth.begin(buffers);
        draw.call(level, pose, buffers.getBuffer(RenderType.lines()), viewer, x, y, z, block, state);
        LineWidth.end(buffers, width);
    }

    @ModifyArgs(method = "renderHitOutline", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/LevelRenderer;renderShape(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/shapes/VoxelShape;DDDFFFF)V"))
    private void maple$outlineColor(Args args) {
        int vanilla = Math.round(args.<Float>get(9) * 255) << 24, argb = PvpHooks.blockOutlineColor(vanilla);
        if (argb == vanilla) return;
        args.set(6, (argb >> 16 & 255) / 255f);
        args.set(7, (argb >> 8 & 255) / 255f);
        args.set(8, (argb & 255) / 255f);
        args.set(9, (argb >>> 24) / 255f);
    }
}
