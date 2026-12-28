package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.ServerDialog;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the dialog behind the widgets of a page that is one. */
@Mixin(Screen.class)
abstract class ScreenMixin {
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void maple$dialog(GuiGraphics g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        ServerDialog dialog = ServerDialog.of((Screen) (Object) this);
        if (dialog == null) return;
        dialog.drawBehind(g);
        ci.cancel();
    }
}
