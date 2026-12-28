package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.Motion;
import dev.mapleclient.client.ui.PauseButtons;
import dev.mapleclient.client.ui.ServerDialog;
import dev.mapleclient.core.anim.Anim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the buttons of the pause menu and of dialogs in Maple's look; every other screen keeps Minecraft's. */
@Mixin(Button.Plain.class)
public abstract class PlainButtonMixin {
    @Unique private Anim.Clock maple$clock;
    @Unique private float maple$hover;

    @Inject(method = "renderContents", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$look(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        ServerDialog dialog = ServerDialog.of(Minecraft.getInstance().screen);
        if (dialog == null && !PauseButtons.restyled(Minecraft.getInstance().screen)) return;
        Button button = (Button) (Object) this;
        if (maple$clock == null) maple$clock = new Anim.Clock();
        maple$hover = Motion.approach(maple$hover, button.active && button.isHoveredOrFocused() ? 1f : 0f, maple$clock.tick(), 18f);
        if (dialog != null) dialog.drawButton(graphics, button, maple$hover);
        else PauseButtons.draw(graphics, button, maple$hover);
        ci.cancel();
    }
}
