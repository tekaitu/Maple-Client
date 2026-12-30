package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Scrollable Tooltips: moves a tooltip that is taller than the screen. Up to 1.19.4 every page draws its own tooltips. */
@Mixin(Screen.class)
public abstract class TooltipPlaceMixin {
    @Redirect(method = "renderTooltipInternal", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;positionTooltip(Lnet/minecraft/client/gui/screens/Screen;IIII)Lorg/joml/Vector2ic;"))
    private Vector2ic maple$placeTooltip(ClientTooltipPositioner positioner, Screen screen, int x, int y, int width, int height) {
        return PvpHooks.placeTooltip(positioner.positionTooltip(screen, x, y, width, height), width, height, screen.height);
    }
}
