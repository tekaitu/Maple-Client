package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Classic PvP: how the player's own hands move. */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Shadow private void applyItemArmTransform(PoseStack pose, HumanoidArm arm, float lowered) { throw new AssertionError(); }
    @Shadow private void applyItemArmAttackTransform(PoseStack pose, HumanoidArm arm, float swing) { throw new AssertionError(); }
    @Shadow public abstract void renderItem(LivingEntity holder, ItemStack stack, ItemDisplayContext context, PoseStack pose, SubmitNodeCollector collector, int light);

    /** The game lowers the item as far as the attack cooldown has left. */
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getItemSwapScale(F)F"), require = 0)
    private float maple$steady(LocalPlayer player, float partialTick) { return PvpHooks.steadyItem() ? 1 : player.getItemSwapScale(partialTick); }

    /** The sword blocks in the shield's place, in the pose the game itself uses for swords that can block. */
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$swordBlock(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing, ItemStack stack, float lowered,
                                  PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (player.isScoping() || !PvpHooks.swordHidesShield(player)) return;
        if (hand == InteractionHand.OFF_HAND) { ci.cancel(); return; }
        if (!player.isUsingItem() || player.getUsedItemHand() != InteractionHand.OFF_HAND) return;
        ci.cancel();
        HumanoidArm arm = player.getMainArm();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        pose.pushPose();
        applyItemArmTransform(pose, arm, lowered);
        if (PvpHooks.swingsWhileUsing()) applyItemArmAttackTransform(pose, arm, swing);
        pose.translate(side * -0.14142136f, 0.08f, 0.14142136f);
        pose.mulPose(Axis.XP.rotationDegrees(-102.25f));
        pose.mulPose(Axis.YP.rotationDegrees(side * 13.365f));
        pose.mulPose(Axis.ZP.rotationDegrees(side * 78.05f));
        renderItem(player, stack, side > 0 ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND, pose, collector, light);
        pose.popPose();
    }

    /** The game stops the swing as soon as the item is used. */
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;applyItemArmTransform(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V"), require = 0)
    private void maple$swing(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing, ItemStack stack, float lowered,
                             PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (swing <= 0 || !player.isUsingItem() || player.getUsedItemHand() != hand || !PvpHooks.swingsWhileUsing()) return;
        applyItemArmAttackTransform(pose, hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite(), swing);
    }
}
