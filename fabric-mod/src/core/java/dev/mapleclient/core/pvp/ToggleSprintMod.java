package dev.mapleclient.core.pvp;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Tap once to sprint or sneak instead of holding the key. */
public final class ToggleSprintMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(Setting.toggle("sprint", "Toggle sprint", "Tap the sprint key once to keep sprinting.", true),
        Setting.toggle("sneak", "Toggle sneak", "Tap the sneak key once to keep sneaking.", false)));

    public String id() { return "toggle_sprint"; }
    public String name() { return "Toggle Sprint/Sneak"; }
    public String description() { return "Tap once to sprint or sneak instead of holding the key."; }
    public ModCategory category() { return ModCategory.MOVEMENT; }
    @Override public int icon() { return Icons.TOGGLE; }
    @Override public List<Setting> settings() { return SETTINGS; }

    public boolean sprint(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "sprint"); }
    public boolean sneak(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "sneak"); }
}
