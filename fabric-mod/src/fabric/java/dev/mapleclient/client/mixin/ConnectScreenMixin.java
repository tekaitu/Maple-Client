package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.ServerDialog;
import dev.mapleclient.core.ui.Dialog;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a server is being joined, as a dialog in Maple's look. */
@Mixin(ConnectScreen.class)
public abstract class ConnectScreenMixin extends Screen implements ServerDialog.Page {
    @Shadow private Component status;
    @Unique private Component maple$shown;
    @Unique private ServerDialog maple$dialog;

    protected ConnectScreenMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$arrange(CallbackInfo ci) {
        maple$dialog = null;
        maple$shown = status;
        if (!ServerDialog.wanted()) return;
        for (GuiEventListener child : children())
            if (child instanceof Button cancel) maple$dialog = new ServerDialog(this, status.getString(), null, List.of(), List.of(), Dialog.Role.OTHER, List.of(cancel));
    }

    /** The status changes from another thread. */
    @Inject(method = "tick", at = @At("TAIL"))
    private void maple$rename(CallbackInfo ci) { if (maple$dialog != null && maple$shown != status) maple$arrange(ci); }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawCenteredString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void maple$status(GuiGraphics g, Font font, Component text, int x, int y, int color) { if (maple$dialog == null) g.drawCenteredString(font, text, x, y, color); }

    @Override public ServerDialog maple$dialog() { return maple$dialog; }
}
