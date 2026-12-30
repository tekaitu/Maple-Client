package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.client.compat.PoseStack;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.ItemEntityRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Item Physics: dropped items lie on the ground. 2D Items: flat ones face the player. Bigger Items: some are larger. The game lifts and turns them in two steps. */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {
    /** Still at the ground under the item, so a larger one stands on it instead of sinking in. */
    @Redirect(method = "setupBobbingItem", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;translatef(FFF)V"), require = 0)
    private void maple$lift(float x, float y, float z, ItemEntity item, double left, double bottom, double back, float partial, BakedModel model) {
        ItemEntityRenderState state = ItemEntityRenderState.fill(item);
        state.maple$rest(item.getId(), item.onGround || item.isInWater());
        state.maple$scale(PvpHooks.itemScale(item.getItem()));
        GlStateManager.translatef(x, (float) bottom, z);
        if (state.maple$scale() != 1) GlStateManager.scalef(state.maple$scale(), state.maple$scale(), state.maple$scale());
        if (PvpHooks.facesPlayer(state) || !PvpHooks.itemsLie()) GlStateManager.translatef(0, y - (float) bottom, 0);
    }

    @Redirect(method = "setupBobbingItem", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;rotatef(FFFF)V"), require = 0)
    private void maple$lay(float degrees, float x, float y, float z) {
        if (PvpHooks.facesPlayer(ItemEntityRenderState.now())) {
            var view = Minecraft.getInstance().getEntityRenderDispatcher();
            GlStateManager.rotatef(180 - view.playerRotY, 0, 1, 0);
            GlStateManager.rotatef(-view.playerRotX, 1, 0, 0);
        } else if (PvpHooks.itemsLie()) {
            PoseStack pose = new PoseStack();
            PvpHooks.layItem(pose, ItemEntityRenderState.now());
            pose.last().pose().apply();
        } else GlStateManager.rotatef(degrees, x, y, z);
    }
}
