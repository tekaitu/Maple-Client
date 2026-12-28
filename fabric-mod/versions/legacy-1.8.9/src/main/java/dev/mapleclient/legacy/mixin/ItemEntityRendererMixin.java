package dev.mapleclient.legacy.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Item Physics: dropped items lie on the ground. 2D Items: flat ones face the player. Bigger Items: some are larger. */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {
    /** How many items a stack is drawn as. */
    @Shadow private int method_10222(ItemStack stack) { throw new AssertionError(); }

    /** Larger around the ground under the item, so that it stands on it instead of sinking in. */
    @Inject(method = "render(Lnet/minecraft/entity/ItemEntity;DDDFF)V",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;pushMatrix()V", ordinal = 0, shift = At.Shift.AFTER))
    private void maple$enlarge(ItemEntity item, double x, double y, double z, float yaw, float tickDelta, CallbackInfo ci) {
        float scale = LegacyMods.itemScale(item.getItemStack());
        if (scale == 1) return;
        GlStateManager.translate(x, y, z);
        GlStateManager.scale(scale, scale, scale);
        GlStateManager.translate(-x, -y, -z);
    }

    /** This places the item and returns how many to draw. */
    @Inject(method = "method_10221", at = @At("HEAD"), cancellable = true)
    private void maple$lay(ItemEntity item, double x, double y, double z, float tickDelta, BakedModel model, CallbackInfoReturnable<Integer> cir) {
        if (!LegacyMods.itemsLie() || LegacyMods.facesPlayer(model) || item.getItemStack().getItem() == null) return;
        int count = method_10222(item.getItemStack());
        LegacyMods.layItem(item, x, y, z, model, count);
        cir.setReturnValue(count);
    }

    /** The only turn here is the slow spin. */
    @Redirect(method = "method_10221", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;rotate(FFFF)V"))
    private void maple$face(float angle, float x, float y, float z, ItemEntity item, double atX, double atY, double atZ, float tickDelta, BakedModel model) {
        if (!LegacyMods.facesPlayer(model)) {
            GlStateManager.rotate(angle, x, y, z);
            return;
        }
        EntityRenderDispatcher view = MinecraftClient.getInstance().getEntityRenderManager();
        GlStateManager.rotate(180 - view.yaw, 0, 1, 0);
        GlStateManager.rotate(view.options.perspective == 2 ? view.pitch : -view.pitch, 1, 0, 0);
    }
}
