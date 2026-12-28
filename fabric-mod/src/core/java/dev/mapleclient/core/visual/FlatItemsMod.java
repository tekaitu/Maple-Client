package dev.mapleclient.core.visual;

import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;

/** Dropped items are pictures that always face the player, as in old versions. Blocks keep their shape. */
public final class FlatItemsMod implements MapleMod {
    public String id() { return "flat_items"; }
    public String name() { return "2D Items"; }
    public String description() { return "Dropped items always face you, like pictures. Blocks stay as they are."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.FLAT_ITEM; }
}
