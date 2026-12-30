package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Classic PvP: how the player's own hands move. Low Fire: the fire before the eyes is moved down. */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Shadow private void applyItemArmTransform(HumanoidArm arm, float lowered) { throw new AssertionError(); }
    @Shadow private void applyItemArmAttackTransform(HumanoidArm arm, float swing) { throw new AssertionError(); }
    @Shadow public abstract void renderItem(LivingEntity holder, ItemStack stack, ItemTransforms.TransformType context, boolean left);

    /** The game lowers the item as far as the attack cooldown has left. */
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getAttackStrengthScale(F)F"), require = 0)
    private float maple$steady(LocalPlayer player, float partialTick) { return PvpHooks.steadyItem() ? 1 : player.getAttackStrengthScale(partialTick); }

    /** The sword blocks in the shield's place, in the pose the game itself uses for swords that can block. */
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$swordBlock(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing, ItemStack stack, float lowered, CallbackInfo ci) {
        if (!PvpHooks.swordHidesShield(player)) return;
        if (hand == InteractionHand.OFF_HAND) { ci.cancel(); return; }
        if (!player.isUsingItem() || player.getUsedItemHand() != InteractionHand.OFF_HAND) return;
        ci.cancel();
        HumanoidArm arm = player.getMainArm();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        GlStateManager.pushMatrix();
        applyItemArmTransform(arm, lowered);
        if (PvpHooks.swingsWhileUsing()) applyItemArmAttackTransform(arm, swing);
        GlStateManager.translatef(side * -0.14142136f, 0.08f, 0.14142136f);
        GlStateManager.rotatef(-102.25f, 1, 0, 0);
        GlStateManager.rotatef(side * 13.365f, 0, 1, 0);
        GlStateManager.rotatef(side * 78.05f, 0, 0, 1);
        renderItem(player, stack, side > 0 ? ItemTransforms.TransformType.FIRST_PERSON_RIGHT_HAND : ItemTransforms.TransformType.FIRST_PERSON_LEFT_HAND, side < 0);
        GlStateManager.popMatrix();
    }

    /** The game stops the swing as soon as the item is used. */
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;applyItemArmTransform(Lnet/minecraft/world/entity/HumanoidArm;F)V"), require = 0)
    private void maple$swing(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing, ItemStack stack, float lowered, CallbackInfo ci) {
        if (swing <= 0 || !player.isUsingItem() || player.getUsedItemHand() != hand || !PvpHooks.swingsWhileUsing()) return;
        applyItemArmAttackTransform(hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite(), swing);
    }

    /** The shift is wrapped in its own push and pop, so nothing else is moved. */
    @Inject(method = "renderFire", at = @At("HEAD"), require = 0)
    private void maple$fireDown(CallbackInfo ci) {
        float offset = PvpHooks.fireOffset();
        if (offset > 0) { GlStateManager.pushMatrix(); GlStateManager.translatef(0, -offset, 0); }
    }

    @Inject(method = "renderFire", at = @At("RETURN"), require = 0)
    private void maple$fireBack(CallbackInfo ci) { if (PvpHooks.fireWasShifted()) GlStateManager.popMatrix(); }
}
