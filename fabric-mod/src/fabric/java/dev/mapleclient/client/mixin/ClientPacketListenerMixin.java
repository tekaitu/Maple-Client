package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Chat Tools: when the server closes the player's menus, the chat stays open. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Redirect(method = "handleContainerClose", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;clientSideCloseContainer()V"), require = 0)
    private void maple$keepChat(LocalPlayer player) {
        boolean writing = Minecraft.getInstance().screen instanceof ChatScreen && player.containerMenu == player.inventoryMenu;
        if (!writing || !PvpHooks.chatStaysOpen()) player.clientSideCloseContainer();
    }
}
