package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.ui.Dialog;
import dev.mapleclient.legacy.ui.LegacyDialog;
import com.google.common.base.Predicate;
import net.minecraft.client.gui.screen.AddServerScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.resource.language.I18n;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adding and changing a server, as a dialog in Maple's look. */
@Mixin(AddServerScreen.class)
public abstract class AddServerScreenMixin extends Screen implements LegacyDialog.Page {
    @Shadow @Final private ServerInfo server;
    @Shadow private TextFieldWidget addressField;
    @Shadow private TextFieldWidget serverNameField;
    @Shadow private Predicate<String> addressTextFilter;
    @Unique private LegacyDialog maple$dialog;

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$arrange(CallbackInfo ci) {
        maple$dialog = null;
        if (!LegacyDialog.wanted()) return;
        // The game calls both "Edit Server Info".
        String title = I18n.translate(server.address.isEmpty() ? "selectServer.add" : "addServer.title");
        maple$dialog = new LegacyDialog(this, title, "", new String[] {I18n.translate("addServer.enterName"), I18n.translate("addServer.enterIp")},
            Dialog.Role.MAIN, buttons.get(2), buttons.get(1), buttons.get(0));
        serverNameField = maple$dialog.field(serverNameField);
        addressField = maple$dialog.field(addressField);
        addressField.setTextPredicate(addressTextFilter);
    }

    @Override public ButtonWidget maple$cancel() { return buttons.get(1); }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void maple$draw(int mouseX, int mouseY, float tickDelta, CallbackInfo ci) {
        if (maple$dialog == null) return;
        maple$dialog.render(client, buttons, mouseX, mouseY);
        ci.cancel();
    }

    @Override public LegacyDialog maple$dialog() { return maple$dialog; }
    @Override public void maple$press(ButtonWidget button) { buttonClicked(button); }
}
