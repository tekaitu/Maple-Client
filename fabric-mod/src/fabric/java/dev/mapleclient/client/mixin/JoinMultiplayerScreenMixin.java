package dev.mapleclient.client.mixin;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The list can be opened while playing, from the Multiplayer tab. The world has to be left properly before another server is joined. */
@Mixin(JoinMultiplayerScreen.class)
public abstract class JoinMultiplayerScreenMixin extends Screen {
    @Shadow @Final @Mutable private Screen lastScreen;

    private JoinMultiplayerScreenMixin(Component title) { super(title); }

    @Inject(method = "join", at = @At("HEAD"), require = 0)
    private void maple$leaveFirst(ServerData server, CallbackInfo ci) {
        if (minecraft.level == null) return;
        minecraft.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
        // The pause menu that this list came from has no world any more.
        lastScreen = new TitleScreen();
    }
}
