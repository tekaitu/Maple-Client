package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.ui.Dialog;
import dev.mapleclient.legacy.ui.LegacyDialog;
import net.minecraft.client.gui.screen.DirectConnectScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.resource.language.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Joining a server by its address, as a dialog in Maple's look. */
@Mixin(DirectConnectScreen.class)
public abstract class DirectConnectScreenMixin extends Screen implements LegacyDialog.Page {
    @Shadow private TextFieldWidget serverField;
    @Unique private LegacyDialog maple$dialog;

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$arrange(CallbackInfo ci) {
        maple$dialog = null;
        if (!LegacyDialog.wanted()) return;
        maple$dialog = new LegacyDialog(this, I18n.translate("selectServer.direct"), "", new String[] {I18n.translate("addServer.enterIp")},
            Dialog.Role.MAIN, buttons.get(1), buttons.get(0));
        serverField = maple$dialog.field(serverField);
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
