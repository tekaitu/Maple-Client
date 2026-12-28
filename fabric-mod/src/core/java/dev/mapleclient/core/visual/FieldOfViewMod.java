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

/** How much the field of view follows what the player does. Newer versions have an option of their own ("FOV Effects"), so only old ones list it. */
public final class FieldOfViewMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.slider("movement", "Speed changes", "How much sprinting, flying and speed effects widen the view. 0% keeps it steady.", 0, 0, 100, 10, "%"),
        Setting.slider("bow", "Bow zoom", "How much drawing a bow zooms in.", 100, 0, 100, 10, "%"),
        Setting.toggle("water", "Underwater zoom", "The game's narrower view while your head is under water.", true)));

    public String id() { return "field_of_view"; }
    public String name() { return "Field of View"; }
    public String description() { return "Keeps the view steady when you sprint, draw a bow or dive."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.VIEW; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /**
     * What the game multiplies the field of view with.
     *
     * @param vanilla the game's own factor, from speed and bow together
     * @param bow the part of it that comes from drawing a bow, 1 when there is none
     */
    public float factor(MapleConfig c, float vanilla, float bow) {
        return part(c, "movement", vanilla / bow) * part(c, "bow", bow);
    }

    private static float left(MapleConfig c, String key) { return ModSettings.number(c, "field_of_view", SETTINGS, key) / 100f; }
    private static float part(MapleConfig c, String key, float factor) { return 1 + (factor - 1) * left(c, key); }

    public boolean water(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "water"); }
}
