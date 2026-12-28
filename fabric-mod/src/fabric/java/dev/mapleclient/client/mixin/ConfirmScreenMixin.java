package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.ServerDialog;
import dev.mapleclient.core.ui.Dialog;
import java.util.List;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game's questions, such as whether to delete a server or a world, as a dialog in Maple's look. Screens that build on it keep their own. */
@Mixin(ConfirmScreen.class)
public abstract class ConfirmScreenMixin extends Screen implements ServerDialog.Page {
    @Shadow @Final private Component message;
    @Shadow protected Component yesButtonComponent;
    @Shadow protected Button yesButton;
    @Shadow protected Button noButton;
    @Unique private ServerDialog maple$dialog;

    protected ConfirmScreenMixin(Component title) { super(title); }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void maple$arrange(CallbackInfo ci) {
        maple$dialog = null;
        if (!ServerDialog.wanted() || (Object) getClass() != ConfirmScreen.class || yesButton == null || noButton == null) return;
        for (GuiEventListener child : children()) if (child instanceof AbstractStringWidget text) text.visible = false;
        boolean deletes = yesButtonComponent.equals(Component.translatable("selectServer.deleteButton")) || yesButtonComponent.equals(Component.translatable("selectWorld.deleteButton"));
        maple$dialog = new ServerDialog(this, title.getString(), message, List.of(), List.of(), deletes ? Dialog.Role.DANGER : Dialog.Role.MAIN, List.of(noButton, yesButton));
    }

    @Override public ServerDialog maple$dialog() { return maple$dialog; }
}
