package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.ServerDialog;
import dev.mapleclient.core.ui.Dialog;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Why a server could not be joined, or closed the connection, as a dialog in Maple's look. */
@Mixin(DisconnectedScreen.class)
public abstract class DisconnectedScreenMixin extends Screen implements ServerDialog.Page {
    @Shadow @Final private DisconnectionDetails details;
    @Unique private ServerDialog maple$dialog;

    protected DisconnectedScreenMixin(Component title) { super(title); }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void maple$arrange(CallbackInfo ci) {
        maple$dialog = null;
        if (!ServerDialog.wanted()) return;
        List<Button> buttons = new ArrayList<>();
        for (GuiEventListener child : children()) {
            if (child instanceof AbstractStringWidget text) text.visible = false;
            else if (child instanceof Button button) buttons.add(button);
        }
        if (!buttons.isEmpty()) maple$dialog = new ServerDialog(this, title.getString(), details.reason(), List.of(), List.of(), Dialog.Role.MAIN, buttons);
    }

    @Override public ServerDialog maple$dialog() { return maple$dialog; }
}
