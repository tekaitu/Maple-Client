package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Scrollable Tooltips: moves a tooltip that is taller than the screen. It is a no-op while the module is off. */
@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsMixin {
    @Redirect(method = "renderTooltip", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;positionTooltip(IIIIII)Lorg/joml/Vector2ic;"))
    private Vector2ic maple$placeTooltip(ClientTooltipPositioner positioner, int screenWidth, int screenHeight, int x, int y, int width, int height) {
        return PvpHooks.placeTooltip(positioner.positionTooltip(screenWidth, screenHeight, x, y, width, height), width, height, screenHeight);
    }
}
