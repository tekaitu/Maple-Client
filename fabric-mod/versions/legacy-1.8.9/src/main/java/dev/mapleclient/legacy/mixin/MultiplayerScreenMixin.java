package dev.mapleclient.legacy.mixin;

import io.netty.channel.epoll.Epoll;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes "Can't connect to server" for servers that are fine, the first time that the list opens. Also Server Switcher: the list was opened from inside a world, which has to be left properly before the next server is joined.
 */
@Mixin(MultiplayerScreen.class)
public abstract class MultiplayerScreenMixin extends Screen {
    @Shadow private Screen parent;

    /**
     * The threads that ask the servers all need the game's network threads, which the first one to ask creates. The game does not make the
     * others wait for that, so they fail. Here they exist before anyone asks.
     */
    @Inject(method = "init", at = @At("HEAD"))
    private void maple$prepareNetwork(CallbackInfo ci) {
        ClientConnection.field_11553.get();
        if (Epoll.isAvailable()) ClientConnection.field_11554.get();
    }

    @Inject(method = "connect(Lnet/minecraft/client/network/ServerInfo;)V", at = @At("HEAD"))
    private void maple$leaveFirst(ServerInfo server, CallbackInfo ci) {
        if (client.world == null) return;
        client.world.disconnect();
        client.connect((ClientWorld) null);
        // The pause menu that this list came from has no world any more.
        parent = new TitleScreen();
    }
}
