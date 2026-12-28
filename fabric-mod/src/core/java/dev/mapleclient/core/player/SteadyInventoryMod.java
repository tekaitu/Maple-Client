package dev.mapleclient.core.player;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;

/** On old versions the inventory moves to the right while a potion works. This keeps it in the middle, as newer versions do. */
public final class SteadyInventoryMod implements MapleMod {
    /** The list of effects begins this far to the left of the inventory. */
    private static final int EFFECTS = 124;

    public String id() { return "steady_inventory"; }
    public String name() { return "Steady Inventory"; }
    public String description() { return "Keeps your inventory in the middle while a potion works. Newer versions of the game do this themselves."; }
    public ModCategory category() { return ModCategory.PLAYER; }
    @Override public int icon() { return Icons.STEADY_INVENTORY; }

    /** Where the inventory begins from the left. In a window too small for the effects beside it, it stays where the game put it. */
    public int left(MapleConfig c, int screen, int inventory, int game) {
        int middle = (screen - inventory) / 2;
        return enabled(c) && middle >= EFFECTS ? middle : game;
    }
}
