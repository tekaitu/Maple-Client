package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.player.LeaveGuardMod;
import dev.mapleclient.core.player.ServerSwitcherMod;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.mod.LegacyMods;
import dev.mapleclient.legacy.ui.LegacyPauseMenu;
import dev.mapleclient.legacy.ui.MapleLegacyDashboardScreen;
import dev.mapleclient.legacy.ui.PressButton;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.resource.language.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opens the Maple Dashboard from the pause menu, in the row that Minecraft leaves empty. Also Leave Guard and Server Switcher. */
@Mixin(GameMenuScreen.class)
public abstract class GameMenuScreenMixin extends Screen {
    private static final int SWITCH_ID = 2742, LEAVE_ID = 1;

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$addDashboardButton(CallbackInfo callback) {
        // Between "Advancements" and "Options", on the same grid as the buttons around it.
        int left = width / 2 - 100, top = height / 4 + 56;
        boolean switches = LegacyMods.switchesServers() && !client.isConnectedToRealms();
        method_2219(new PressButton(LegacyPauseMenu.MAPLE_ID, left, top, switches ? 98 : 200, 20, "Maple Client", () -> client.setScreen(new MapleLegacyDashboardScreen(this))));
        if (switches) method_2219(new PressButton(SWITCH_ID, left + 102, top, 98, 20, ServerSwitcherMod.LABEL, () -> client.setScreen(new MultiplayerScreen(this))));
        LegacyMods.LEAVE.reset();
    }

    /** Leave Guard: the first click only changes what the button says. */
    @Override public boolean mouseClicked(double x, double y, int mouseButton) {
        if (mouseButton == 0) for (ButtonWidget button : buttons) {
            if (button.id != LEAVE_ID || !button.active || x < button.x || y < button.y || x >= button.x + button.getWidth() || y >= button.y + 20) continue;
            if (LegacyMods.LEAVE.clicked(LegacyModContext.INSTANCE.config(), client.isIntegratedServerRunning(), System.currentTimeMillis())) break;
            button.playDownSound(client.getSoundManager());
            button.message = LeaveGuardMod.LABEL;
            return true;
        }
        return super.mouseClicked(x, y, mouseButton);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void maple$stopAsking(CallbackInfo callback) {
        if (LegacyMods.LEAVE.asking(System.currentTimeMillis())) return;
        for (ButtonWidget button : buttons)
            if (button.id == LEAVE_ID && button.message.equals(LeaveGuardMod.LABEL))
                button.message = I18n.translate(client.isIntegratedServerRunning() ? "menu.returnToMenu" : "menu.disconnect");
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/GameMenuScreen;drawCenteredString(Lnet/minecraft/client/font/TextRenderer;Ljava/lang/String;III)V"))
    private void maple$name(GameMenuScreen menu, TextRenderer font, String name, int x, int y, int color) {
        if (LegacyPauseMenu.restyled()) LegacyPauseMenu.name(name, x, y);
        else menu.drawCenteredString(font, name, x, y, color);
    }
}
