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

/** Looks around the player's character while it keeps facing the same way. What the player aims at does not change. */
public final class PerspectiveMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.toggle("tap", "Tap instead of hold", "Tap the key once to start and again to stop.", false)));
    public final FreeLook look = new FreeLook();

    public String id() { return "perspective"; }
    public String name() { return "Perspective"; }
    public String description() { return "Hold the key (Left Alt, see Controls) to look around your character."; }
    public ModCategory category() { return ModCategory.MOVEMENT; }
    @Override public int icon() { return Icons.PERSPECTIVE; }
    @Override public List<Setting> settings() { return SETTINGS; }

    public boolean tap(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "tap"); }
}
