package dev.mapleclient.core.player;

import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;

/** Keys that are held when a menu closes work at once. Newer versions do this by themselves; before 1.13 they had to be pressed again. */
public final class HeldKeysMod implements MapleMod {
    public String id() { return "held_keys"; }
    public String name() { return "Held Keys"; }
    public String description() { return "Keep walking after you close a menu or the chat, without pressing the key again."; }
    public ModCategory category() { return ModCategory.MOVEMENT; }
    @Override public int icon() { return Icons.HELD_KEYS; }
}
