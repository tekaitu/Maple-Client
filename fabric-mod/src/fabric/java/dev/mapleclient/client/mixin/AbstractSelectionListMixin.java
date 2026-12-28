package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.ServerListLook;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The server list: the chosen row in the colours of the theme. All other lists stay as they are. */
@Mixin(AbstractSelectionList.class)
public abstract class AbstractSelectionListMixin {
    @Inject(method = "renderSelection", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$selection(GuiGraphics g, @Coerce LayoutElement entry, int color, CallbackInfo ci) {
        if (!((Object) this instanceof ServerSelectionList) || !ServerListLook.applies()) return;
        ServerListLook.selection(g, entry.getX(), entry.getY(), entry.getWidth(), entry.getHeight());
        ci.cancel();
    }
}
