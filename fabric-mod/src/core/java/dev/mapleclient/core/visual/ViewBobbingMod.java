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

/** Splits the game's "View Bobbing" in two: the world can stand still while the hand keeps swinging along. */
public final class ViewBobbingMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("world", "The world sways", "Off keeps the picture steady while you walk.", false),
        Setting.toggle("hand", "Your hand sways", "The hand and the item in it move as you walk.", true)));

    public String id() { return "view_bobbing"; }
    public String name() { return "Calm View"; }
    public String description() { return "Keeps the world steady while you walk, and lets only your hand sway. Needs the game's \"View Bobbing\"."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.CALM_VIEW; }
    @Override public List<Setting> settings() { return SETTINGS; }

    public boolean worldSways(MapleConfig c) { return !enabled(c) || ModSettings.bool(c, id(), SETTINGS, "world"); }
    public boolean handSways(MapleConfig c) { return !enabled(c) || ModSettings.bool(c, id(), SETTINGS, "hand"); }
}
