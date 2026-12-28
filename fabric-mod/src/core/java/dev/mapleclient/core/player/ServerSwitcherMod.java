package dev.mapleclient.core.player;

import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;

/** Opens the game's own server list from the pause menu. The player stays on their server until they join another one. 1.21.11 has the Multiplayer tab for this. */
public final class ServerSwitcherMod implements MapleMod {
    public static final String LABEL = "Switch Server";

    public String id() { return "server_switcher"; }
    public String name() { return "Server Switcher"; }
    public String description() { return "Opens your server list from the pause menu. You only leave once you join another server."; }
    public ModCategory category() { return ModCategory.UTILITY; }
    @Override public int icon() { return Icons.SERVER_SWITCHER; }
}
