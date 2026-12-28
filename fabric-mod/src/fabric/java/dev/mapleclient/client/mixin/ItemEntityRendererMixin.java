package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.RestingItem;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.world.entity.item.ItemEntity;
import org.joml.Quaternionfc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Item Physics: dropped items lie on the ground. 2D Items: flat ones face the player. Bigger Items: some are larger. The game lifts and turns them in two steps; the second one is replaced by a pose. */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {
    @Unique private static final String SUBMIT = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V";

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V", at = @At("TAIL"), require = 0)
    private void maple$rests(ItemEntity item, ItemEntityRenderState state, float partialTick, CallbackInfo ci) {
        if (!(state instanceof RestingItem resting)) return;
        resting.maple$rest(item.getId(), item.onGround() || item.isInWater());
        resting.maple$scale(PvpHooks.itemScale(item.getItem()));
    }

    /** Here the pose is still at the ground under the item, so a larger one stands on it instead of sinking in. */
    @Inject(method = SUBMIT, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER), require = 0)
    private void maple$enlarge(ItemEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        if (state instanceof RestingItem item && item.maple$scale() != 1) pose.scale(item.maple$scale(), item.maple$scale(), item.maple$scale());
    }

    @Redirect(method = SUBMIT, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"), require = 0)
    private void maple$lift(PoseStack pose, float x, float y, float z, ItemEntityRenderState state, PoseStack same, SubmitNodeCollector collector, CameraRenderState camera) {
        if (PvpHooks.facesPlayer(state) || !PvpHooks.itemsLie()) pose.translate(x, y, z);
    }

    @Redirect(method = SUBMIT, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;mulPose(Lorg/joml/Quaternionfc;)V"), require = 0)
    private void maple$lay(PoseStack pose, Quaternionfc spin, ItemEntityRenderState state, PoseStack same, SubmitNodeCollector collector, CameraRenderState camera) {
        if (PvpHooks.facesPlayer(state)) pose.mulPose(camera.orientation);
        else if (PvpHooks.itemsLie()) PvpHooks.layItem(pose, state);
        else pose.mulPose(spin);
    }
}
