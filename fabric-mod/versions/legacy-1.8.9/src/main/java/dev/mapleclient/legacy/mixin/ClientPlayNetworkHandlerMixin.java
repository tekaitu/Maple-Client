package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.player.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Chat Tools: when the server closes the player's menus, the chat stays open. */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class ClientPlayNetworkHandlerMixin {
    @Redirect(method = "onCloseScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/ClientPlayerEntity;closeScreen()V"))
    private void maple$keepChat(ClientPlayerEntity player) {
        boolean writing = MinecraftClient.getInstance().currentScreen instanceof ChatScreen && player.openScreenHandler == player.playerScreenHandler;
        if (!writing || !LegacyMods.chatStaysOpen()) player.closeScreen();
    }
}
