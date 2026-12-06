package dev.cirrus.client.mixin;

import dev.cirrus.client.mod.ArmorTint;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Vanilla submits every armour layer (base, glint, trim) with {@code OverlayTexture.NO_OVERLAY}, which is why armour never flashes when its
 * wearer is hit. While Hit Color is on, the overlay argument of those {@code submitModel} calls becomes the wearer's overlay (see {@link ArmorTint}).
 * The argument is changed at the call, because a field-read injection point did not match the {@code NO_OVERLAY} reads in the 1.21.11 bytecode.
 */
@Mixin(EquipmentLayerRenderer.class)
public abstract class EquipmentLayerRendererMixin {
    @ModifyArg(
        method = "renderLayers",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/TextureAtlasSprite;ILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"),
        index = 5, require = 0, expect = 1)
    private int maple$armorOverlay(int overlay) {
        return ArmorTint.overlay(overlay);
    }
}
