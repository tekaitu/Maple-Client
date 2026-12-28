package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.ui.Dialog;
import dev.mapleclient.legacy.ui.LegacyDialog;
import net.minecraft.client.gui.screen.ConnectScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a server is being joined, as a dialog in Maple's look. */
@Mixin(ConnectScreen.class)
public abstract class ConnectScreenMixin extends Screen implements LegacyDialog.Page {
    @Shadow private ClientConnection connection;
    @Unique private LegacyDialog maple$dialog;
    @Unique private boolean maple$connected;

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$arrange(CallbackInfo ci) {
        maple$connected = connection != null;
        maple$dialog = !LegacyDialog.wanted() ? null
            : new LegacyDialog(this, I18n.translate(maple$connected ? "connect.authorizing" : "connect.connecting"), "", new String[0], Dialog.Role.OTHER, buttons.get(0));
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void maple$rename(CallbackInfo ci) {
        if (maple$dialog != null && maple$connected != (connection != null)) maple$arrange(ci);
    }

    /** The game does not leave this page with Escape either. */
    @Override public ButtonWidget maple$cancel() { return null; }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void maple$draw(int mouseX, int mouseY, float tickDelta, CallbackInfo ci) {
        if (maple$dialog == null) return;
        maple$dialog.render(client, buttons, mouseX, mouseY);
        ci.cancel();
    }

    @Override public LegacyDialog maple$dialog() { return maple$dialog; }
    @Override public void maple$press(ButtonWidget button) { buttonClicked(button); }
}
