package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.ServerDialog;
import dev.mapleclient.core.ui.Dialog;
import dev.mapleclient.client.ui.MapleEditBox;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.DirectJoinServerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Joining a server by its address, as a dialog in Maple's look. */
@Mixin(DirectJoinServerScreen.class)
public abstract class DirectJoinServerScreenMixin extends Screen implements ServerDialog.Page {
    @Shadow private Button selectButton;
    @Shadow private EditBox ipEdit;
    @Unique private ServerDialog maple$dialog;

    protected DirectJoinServerScreenMixin(Component title) { super(title); }

    @Redirect(method = "init", at = @At(value = "NEW", target = "(Lnet/minecraft/client/gui/Font;IIIILnet/minecraft/network/chat/Component;)Lnet/minecraft/client/gui/components/EditBox;"))
    private EditBox maple$field(Font font, int x, int y, int w, int h, Component name) {
        return ServerDialog.wanted() ? new MapleEditBox(font, x, y, w, h, name) : new EditBox(font, x, y, w, h, name);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$arrange(CallbackInfo ci) {
        maple$dialog = null;
        if (!ServerDialog.wanted()) return;
        for (GuiEventListener child : children())
            if (child instanceof Button cancel && cancel != selectButton)
                maple$dialog = new ServerDialog(this, title.getString(), null, List.of(Component.translatable("manageServer.enterIp").getString()), List.of(ipEdit), Dialog.Role.MAIN, List.of(cancel, selectButton));
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawCenteredString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void maple$title(GuiGraphics g, Font font, Component text, int x, int y, int color) { if (maple$dialog == null) g.drawCenteredString(font, text, x, y, color); }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void maple$label(GuiGraphics g, Font font, Component text, int x, int y, int color) { if (maple$dialog == null) g.drawString(font, text, x, y, color); }

    @Override public ServerDialog maple$dialog() { return maple$dialog; }
}
