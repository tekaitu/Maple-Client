package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.ItemEntityRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.world.entity.item.ItemEntity;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Item Physics: dropped items lie on the ground. 2D Items: flat ones face the player. Bigger Items: some are larger. The game lifts and turns them in two steps; the second one is replaced by a pose. */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {
    @Unique private static final String DRAW = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    /** Here the pose is still at the ground under the item, so a larger one stands on it instead of sinking in. */
    @Inject(method = DRAW, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER), require = 0)
    private void maple$enlarge(ItemEntity item, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        ItemEntityRenderState state = ItemEntityRenderState.fill(item);
        state.maple$rest(item.getId(), item.onGround() || item.isInWater());
        state.maple$scale(PvpHooks.itemScale(item.getItem()));
        if (state.maple$scale() != 1) pose.scale(state.maple$scale(), state.maple$scale(), state.maple$scale());
    }

    @Redirect(method = DRAW, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"), require = 0)
    private void maple$lift(PoseStack pose, float x, float y, float z) {
        if (PvpHooks.facesPlayer(ItemEntityRenderState.now()) || !PvpHooks.itemsLie()) pose.translate(x, y, z);
    }

    @Redirect(method = DRAW, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;mulPose(Lorg/joml/Quaternionf;)V"), require = 0)
    private void maple$lay(PoseStack pose, Quaternionf spin) {
        if (PvpHooks.facesPlayer(ItemEntityRenderState.now())) pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        else if (PvpHooks.itemsLie()) PvpHooks.layItem(pose, ItemEntityRenderState.now());
        else pose.mulPose(spin);
    }
}
