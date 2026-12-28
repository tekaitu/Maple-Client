package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.Motion;
import dev.mapleclient.client.ui.ServerDialog;
import dev.mapleclient.core.anim.Anim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.CycleButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The button that steps through choices, in a dialog in Maple's look. */
@Mixin(CycleButton.class)
abstract class CycleButtonMixin {
    @Unique private Anim.Clock maple$clock;
    @Unique private float maple$hover;

    @Inject(method = "renderContents", at = @At("HEAD"), cancellable = true)
    private void maple$look(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        ServerDialog dialog = ServerDialog.of(Minecraft.getInstance().screen);
        if (dialog == null) return;
        CycleButton<?> button = (CycleButton<?>) (Object) this;
        if (maple$clock == null) maple$clock = new Anim.Clock();
        maple$hover = Motion.approach(maple$hover, button.active && button.isHoveredOrFocused() ? 1f : 0f, maple$clock.tick(), 18f);
        dialog.drawButton(graphics, button, maple$hover);
        ci.cancel();
    }
}
