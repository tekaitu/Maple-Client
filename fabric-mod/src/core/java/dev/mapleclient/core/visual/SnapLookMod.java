package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Shows the player's character from outside for as long as a key is held, and goes back to the view from before. */
public final class SnapLookMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.choice("view", "View", "From where you see your character.", "Behind", "Behind", "In front")));
    private boolean active;

    public String id() { return "snaplook"; }
    public String name() { return "Snaplook"; }
    public String description() { return "Hold the key (V, see Controls) to see your character from outside."; }
    public ModCategory category() { return ModCategory.MOVEMENT; }
    @Override public int icon() { return Icons.SNAPLOOK; }
    @Override public List<Setting> settings() { return SETTINGS; }

    public boolean front(MapleConfig c) { return ModSettings.get(c, id(), SETTINGS, "view").equals("In front"); }

    /** Call once per tick. Returns true when the view has to change now; {@link #active} says to which. */
    public boolean update(boolean allowed, boolean down) {
        boolean now = allowed && down;
        if (now == active) return false;
        active = now;
        return true;
    }

    public boolean active() { return active; }
}
