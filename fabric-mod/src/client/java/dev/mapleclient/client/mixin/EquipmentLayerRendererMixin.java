package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.ArmorTint;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Vanilla submits every armour layer (base, glint, trim) with {@code OverlayTexture.NO_OVERLAY}, which is why armour never flashes when its
 * wearer is hit. While Hit Color is on, the overlay argument of those {@code submitModel} calls becomes the wearer's overlay (see {@link ArmorTint}).
 * {@code renderLayers} has two overloads and only the long one draws; a name-only selector did not reach it, so the method is named with its full descriptor.
 */
@Mixin(EquipmentLayerRenderer.class)
public abstract class EquipmentLayerRendererMixin {
    @ModifyArg(
        method = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/TextureAtlasSprite;ILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"),
        index = 5, require = 0, expect = 1)
    private int maple$armorOverlay(int overlay) {
        return ArmorTint.overlay(overlay);
    }
}
