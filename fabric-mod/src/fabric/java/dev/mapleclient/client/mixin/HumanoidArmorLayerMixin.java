package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.mod.ArmorTint;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks the armour piece being submitted, so {@link EquipmentLayerRendererMixin} can give it the wearer's hurt overlay (Hit Color on armour). */
@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorLayerMixin {
    @Inject(method = "renderArmorPiece", at = @At("HEAD"), require = 0)
    private void maple$armorBegin(PoseStack pose, SubmitNodeCollector collector, ItemStack stack, EquipmentSlot slot, int light, HumanoidRenderState state, CallbackInfo ci) {
        ArmorTint.begin(state);
    }

    @Inject(method = "renderArmorPiece", at = @At("RETURN"), require = 0)
    private void maple$armorEnd(PoseStack pose, SubmitNodeCollector collector, ItemStack stack, EquipmentSlot slot, int light, HumanoidRenderState state, CallbackInfo ci) {
        ArmorTint.end();
    }
}
