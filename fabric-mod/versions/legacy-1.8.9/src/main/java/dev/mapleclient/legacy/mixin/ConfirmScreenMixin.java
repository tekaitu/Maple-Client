package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.ui.Dialog;
import dev.mapleclient.legacy.ui.LegacyDialog;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.resource.language.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game's questions, such as whether to delete a server or a world, as a dialog in Maple's look. Screens that build on it keep their own. */
@Mixin(ConfirmScreen.class)
public abstract class ConfirmScreenMixin extends Screen implements LegacyDialog.Page {
    @Shadow protected String title;
    @Shadow private String subtitle;
    @Shadow protected String yesText;
    @Unique private LegacyDialog maple$dialog;

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$arrange(CallbackInfo ci) {
        maple$dialog = null;
        if (!LegacyDialog.wanted() || (Object) getClass() != ConfirmScreen.class) return;
        boolean deletes = yesText.equals(I18n.translate("selectServer.deleteButton")) || yesText.equals(I18n.translate("selectWorld.deleteButton"));
        maple$dialog = new LegacyDialog(this, title, subtitle, new String[0], deletes ? Dialog.Role.DANGER : Dialog.Role.MAIN, buttons.get(1), buttons.get(0));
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
