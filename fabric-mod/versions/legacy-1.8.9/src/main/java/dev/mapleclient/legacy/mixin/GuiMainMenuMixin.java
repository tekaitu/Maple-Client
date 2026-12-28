package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.ui.MapleLegacyDashboardScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The way into Maple from Minecraft's own title screen, for players who switched Maple's off. */
@Mixin(TitleScreen.class)
public abstract class GuiMainMenuMixin extends Screen {
    private static final int MAPLE_BUTTON_ID = 2741;

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$addDashboardButton(CallbackInfo callback) {
        // The corner that Minecraft leaves empty at every window size.
        buttons.add(new ButtonWidget(MAPLE_BUTTON_ID, width - 106, 6, 100, 20, "Maple Client"));
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void maple$openDashboard(ButtonWidget button, CallbackInfo callback) {
        if (button.id == MAPLE_BUTTON_ID) {
            client.setScreen(new MapleLegacyDashboardScreen((Screen) (Object) this));
            callback.cancel();
        }
    }
}
