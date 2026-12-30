package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.ArmorTint;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** While Hit Color is on, armour gets the wearer's hurt overlay instead of none (see {@link ArmorTint}). Up to 1.21.1 the armour layer draws it itself. */
@Mixin(HumanoidArmorLayer.class)
public abstract class EquipmentLayerRendererMixin {
    @ModifyArg(method = "renderModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/HumanoidModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"),
        index = 3, require = 0)
    private int maple$armorOverlay(int overlay) { return ArmorTint.overlay(overlay); }

    @ModifyArg(method = "renderTrim", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/HumanoidModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"),
        index = 3, require = 0)
    private int maple$trimOverlay(int overlay) { return ArmorTint.overlay(overlay); }
}
