package dev.mapleclient.client.mixin;

import dev.mapleclient.client.runtime.MapleNearbyServerAccess;
import net.minecraft.client.server.LanServer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Lets Maple's server page show the details of a game on the player's own network. */
@Mixin(targets = "net.minecraft.client.gui.screens.multiplayer.ServerSelectionList$NetworkServerEntry")
abstract class NetworkServerEntryMixin implements MapleNearbyServerAccess {
    @Shadow @Final protected LanServer serverData;

    @Override public LanServer maple$server() { return serverData; }
}
