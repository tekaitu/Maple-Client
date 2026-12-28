package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.ServerDialog;
import dev.mapleclient.core.ui.Dialog;
import dev.mapleclient.client.ui.MapleEditBox;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ManageServerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adding and changing a server, as a dialog in Maple's look. */
@Mixin(ManageServerScreen.class)
public abstract class ManageServerScreenMixin extends Screen implements ServerDialog.Page {
    @Shadow private Button addButton;
    @Shadow private EditBox ipEdit;
    @Shadow private EditBox nameEdit;
    @Unique private ServerDialog maple$dialog;

    protected ManageServerScreenMixin(Component title) { super(title); }

    @Redirect(method = "init", at = @At(value = "NEW", target = "(Lnet/minecraft/client/gui/Font;IIIILnet/minecraft/network/chat/Component;)Lnet/minecraft/client/gui/components/EditBox;"))
    private EditBox maple$field(Font font, int x, int y, int w, int h, Component name) {
        return ServerDialog.wanted() ? new MapleEditBox(font, x, y, w, h, name) : new EditBox(font, x, y, w, h, name);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$arrange(CallbackInfo ci) {
        maple$dialog = null;
        if (!ServerDialog.wanted()) return;
        List<AbstractWidget> order = new ArrayList<>();
        Button cancel = null;
        for (GuiEventListener child : children()) {
            if (child instanceof CycleButton<?> packs) order.add(packs);
            else if (child instanceof Button button && button != addButton) cancel = button;
        }
        if (cancel == null) return;
        order.add(cancel);
        order.add(addButton);
        maple$dialog = new ServerDialog(this, title.getString(), null,
            List.of(Component.translatable("manageServer.enterName").getString(), Component.translatable("manageServer.enterIp").getString()), List.of(nameEdit, ipEdit), Dialog.Role.MAIN, order);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawCenteredString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void maple$title(GuiGraphics g, Font font, Component text, int x, int y, int color) { if (maple$dialog == null) g.drawCenteredString(font, text, x, y, color); }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void maple$label(GuiGraphics g, Font font, Component text, int x, int y, int color) { if (maple$dialog == null) g.drawString(font, text, x, y, color); }

    @Override public ServerDialog maple$dialog() { return maple$dialog; }
}
