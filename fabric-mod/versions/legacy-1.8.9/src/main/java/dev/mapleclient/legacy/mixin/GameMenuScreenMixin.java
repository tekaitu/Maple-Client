package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.ui.MapleLegacyDashboardScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opens the Maple Dashboard from the pause menu, in the same corner as on the title screen. */
@Mixin(GameMenuScreen.class)
public abstract class GameMenuScreenMixin extends Screen {
    private static final int MAPLE_BUTTON_ID = 2741;

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$addDashboardButton(CallbackInfo callback) {
        buttons.add(new ButtonWidget(MAPLE_BUTTON_ID, Math.max(10, width - 112), Math.max(10, height - 32), 100, 20, "Maple Client"));
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void maple$openDashboard(ButtonWidget button, CallbackInfo callback) {
        if (button.id != MAPLE_BUTTON_ID) return;
        client.setScreen(new MapleLegacyDashboardScreen((Screen) (Object) this));
        callback.cancel();
    }
}
