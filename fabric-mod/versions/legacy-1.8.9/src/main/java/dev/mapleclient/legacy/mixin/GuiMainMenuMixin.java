package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.ui.MapleLegacyDashboardScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds an actual entry point to the Maple dashboard without replacing the vanilla title screen. */
@Mixin(TitleScreen.class)
public abstract class GuiMainMenuMixin extends Screen {
    private static final int MAPLE_BUTTON_ID = 2741;

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$addDashboardButton(CallbackInfo callback) {
        int x = Math.max(10, width - 112);
        int y = Math.max(10, height - 32);
        buttons.add(new ButtonWidget(MAPLE_BUTTON_ID, x, y, 100, 20, "Maple Client"));
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void maple$openDashboard(ButtonWidget button, CallbackInfo callback) {
        if (button.id == MAPLE_BUTTON_ID) {
            client.setScreen(new MapleLegacyDashboardScreen((Screen) (Object) this));
            callback.cancel();
        }
    }
}
