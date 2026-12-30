package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.ui.MapleLegacyDashboardScreen;
import dev.mapleclient.legacy.ui.PressButton;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The way into Maple from Minecraft's own title screen, for players who switched Maple's off. */
@Mixin(TitleScreen.class)
public abstract class GuiMainMenuMixin extends Screen {
    @Inject(method = "init", at = @At("TAIL"))
    private void maple$addDashboardButton(CallbackInfo callback) {
        // The corner that Minecraft leaves empty at every window size.
        method_2219(new PressButton(2741, width - 106, 6, 100, 20, "Maple Client", () -> client.setScreen(new MapleLegacyDashboardScreen(this))));
    }
}
