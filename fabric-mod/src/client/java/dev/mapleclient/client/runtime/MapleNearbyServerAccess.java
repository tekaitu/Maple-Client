package dev.mapleclient.client.runtime;

import net.minecraft.client.server.LanServer;

/** A row of the server list for a game that is open on the player's own network. */
public interface MapleNearbyServerAccess {
    LanServer maple$server();
}
