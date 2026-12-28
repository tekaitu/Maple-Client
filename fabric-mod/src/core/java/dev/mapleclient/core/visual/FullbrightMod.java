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

/** Lights up dark areas by pushing the game's own brightness setting past its limit. The player's setting is not changed. */
public final class FullbrightMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.slider("level", "Brightness", "How far dark areas are lit up. 100% makes everything fully bright.", 100, 10, 100, 10, "%")));

    public String id() { return "fullbright"; }
    public String name() { return "Fullbright"; }
    public String description() { return "Full brightness in dark areas."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.SUN; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** The brightness to use in place of the game's, whose own slider ends at 1. */
    public float brightness(MapleConfig c) { return 1f + 14f * ModSettings.number(c, id(), SETTINGS, "level") / 100f; }
}
