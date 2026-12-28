package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.legacy.ui.LegacyPauseMenu;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the buttons of the pause menu, the server list and the dialogs in Maple's look; every other screen keeps Minecraft's. */
@Mixin(ButtonWidget.class)
public abstract class ButtonWidgetMixin {
    @Shadow protected int height;
    @Shadow protected boolean hovered;
    @Shadow public boolean visible;
    @Unique private Anim.Clock maple$clock;
    @Unique private float maple$hover;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void maple$look(MinecraftClient client, int mouseX, int mouseY, CallbackInfo ci) {
        ButtonWidget button = (ButtonWidget) (Object) this;
        if (!visible || !LegacyPauseMenu.restyled(button)) return;
        if (maple$clock == null) maple$clock = new Anim.Clock();
        hovered = mouseX >= button.x && mouseY >= button.y && mouseX < button.x + button.getWidth() && mouseY < button.y + height;
        maple$hover = LegacyPauseMenu.draw(button, height, hovered, maple$hover, maple$clock.tick());
        ci.cancel();
    }
}
