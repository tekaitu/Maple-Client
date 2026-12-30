package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Classic PvP: how the player's own hands move. Since 26.3 the game draws them from a state that it collects before. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsMixin {
    @Shadow private void applyItemArmTransform(PoseStack pose, HumanoidArm arm, float lowered) { throw new AssertionError(); }
    @Shadow private void applyItemArmAttackTransform(PoseStack pose, HumanoidArm arm, float swing) { throw new AssertionError(); }

    /** The sword blocks in the shield's place, in the pose the game itself uses for swords that can block. */
    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$swordBlock(PlayerRenderState players, FirstPersonHandsAndItemsRenderState state, float partialTick, float pitch, InteractionHand hand, float swing,
                                  ItemStack stack, float lowered, PoseStack pose, SubmitNodeCollector nodes, int light, CallbackInfo ci) {
        AvatarRenderState player = players.avatarRenderState;
        var owner = Minecraft.getInstance().player;
        if (state.isScoping || player == null || owner == null || !PvpHooks.swordHidesShield(owner)) return;
        if (hand == InteractionHand.OFF_HAND) { ci.cancel(); return; }
        if (!player.isUsingItem || player.useItemHand != InteractionHand.OFF_HAND) return;
        ci.cancel();
        int side = player.mainArm == HumanoidArm.RIGHT ? 1 : -1;
        pose.pushPose();
        applyItemArmTransform(pose, player.mainArm, lowered);
        if (PvpHooks.swingsWhileUsing()) applyItemArmAttackTransform(pose, player.mainArm, swing);
        pose.translate(side * -0.14142136f, 0.08f, 0.14142136f);
        pose.rotateDegrees(Axis.XP, -102.25f);
        pose.rotateDegrees(Axis.YP, side * 13.365f);
        pose.rotateDegrees(Axis.ZP, side * 78.05f);
        state.mainHandRenderState.submit(pose, nodes, light, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }

    /** The game stops the swing as soon as the item is used. */
    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;applyItemArmTransform(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V"), require = 0)
    private void maple$swing(PlayerRenderState players, FirstPersonHandsAndItemsRenderState state, float partialTick, float pitch, InteractionHand hand, float swing,
                             ItemStack stack, float lowered, PoseStack pose, SubmitNodeCollector nodes, int light, CallbackInfo ci) {
        AvatarRenderState player = players.avatarRenderState;
        if (swing <= 0 || player == null || !player.isUsingItem || player.useItemHand != hand || !PvpHooks.swingsWhileUsing()) return;
        applyItemArmAttackTransform(pose, hand == InteractionHand.MAIN_HAND ? player.mainArm : player.mainArm.getOpposite(), swing);
    }
}
