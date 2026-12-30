package dev.mapleclient.legacy.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.render.model.json.ModelTransformation;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Low fire: moves the fire overlay down. Classic PvP: how the held item moves. */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
    @Shadow private void applyHandOffset(Arm arm, float lowered) { throw new AssertionError(); }
    @Shadow private void applyEquipAndSwingOffset(Arm arm, float swing) { throw new AssertionError(); }
    @Shadow public abstract void renderItem(LivingEntity holder, ItemStack stack, ModelTransformation.Mode mode, boolean left);

    /** The game lowers the item as far as the attack cooldown has left. */
    @Redirect(method = "updateHeldItems()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/ClientPlayerEntity;getAttackCooldownProgress(F)F"))
    private float maple$steady(ClientPlayerEntity player, float tickDelta) { return LegacyMods.steadyItem() ? 1 : player.getAttackCooldownProgress(tickDelta); }

    /** The sword blocks in the shield's place, in the pose of 1.8. */
    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), cancellable = true)
    private void maple$swordBlock(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand, float swing, ItemStack stack, float lowered, CallbackInfo ci) {
        if (!LegacyMods.swordHidesShield(player)) return;
        if (hand == Hand.OFF_HAND) { ci.cancel(); return; }
        if (!player.isUsingItem() || player.getActiveHand() != Hand.OFF_HAND) return;
        ci.cancel();
        Arm arm = player.getMainArm();
        int side = arm == Arm.RIGHT ? 1 : -1;
        GlStateManager.pushMatrix();
        applyHandOffset(arm, lowered);
        if (LegacyMods.swingsWhileUsing()) applyEquipAndSwingOffset(arm, swing);
        GlStateManager.translate(side * -0.14142136f, 0.08f, 0.14142136f);
        GlStateManager.rotate(-102.25f, 1, 0, 0);
        GlStateManager.rotate(side * 13.365f, 0, 1, 0);
        GlStateManager.rotate(side * 78.05f, 0, 0, 1);
        renderItem(player, stack, side > 0 ? ModelTransformation.Mode.FIRST_PERSON_RIGHT_HAND : ModelTransformation.Mode.FIRST_PERSON_LEFT_HAND, side < 0);
        GlStateManager.popMatrix();
    }

    /** The game stops the swing as soon as the item is used. */
    @Inject(method = "renderFirstPersonItem", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/client/render/item/HeldItemRenderer;applyHandOffset(Lnet/minecraft/util/Arm;F)V"))
    private void maple$swing(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand, float swing, ItemStack stack, float lowered, CallbackInfo ci) {
        if (swing <= 0 || !player.isUsingItem() || player.getActiveHand() != hand || !LegacyMods.swingsWhileUsing()) return;
        applyEquipAndSwingOffset(hand == Hand.MAIN_HAND ? player.getMainArm() : player.getMainArm().method_5928(), swing);
    }

    @Inject(method = "renderFireOverlay(F)V", at = @At("HEAD"))
    private void maple$lower(float tickDelta, CallbackInfo ci) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(0f, -LegacyMods.fireOffset(), 0f);
    }

    @Inject(method = "renderFireOverlay(F)V", at = @At("RETURN"))
    private void maple$restore(float tickDelta, CallbackInfo ci) { GlStateManager.popMatrix(); }
}
