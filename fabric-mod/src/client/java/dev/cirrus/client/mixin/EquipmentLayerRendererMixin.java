package dev.cirrus.client.mixin;

import dev.cirrus.client.mod.ArmorTint;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Vanilla submits every armour layer (base, dye overlay, trim, glint) with {@code OverlayTexture.NO_OVERLAY}, which is why armour never
 * flashes when its wearer is hit. While Hit Color is on, those reads return the wearer's overlay instead (see {@link ArmorTint}).
 */
@Mixin(EquipmentLayerRenderer.class)
public abstract class EquipmentLayerRendererMixin {
    @Redirect(method = "renderLayers", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/texture/OverlayTexture;NO_OVERLAY:I", opcode = Opcodes.GETSTATIC), require = 0, expect = 1)
    private int maple$armorOverlay() {
        return ArmorTint.overlay(OverlayTexture.NO_OVERLAY);
    }
}
