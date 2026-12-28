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

/** How much the camera tilts when the player is hurt. The tilt of dying stays as it is. */
public final class HurtCameraMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.slider("strength", "Shake", "How much of the game's own shake is left. 0% keeps the camera still.", 0, 0, 100, 10, "%")));

    public String id() { return "hurt_camera"; }
    public String name() { return "Hurt Camera"; }
    public String description() { return "Weakens or removes the camera shake when you take damage."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.TILT; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** What to multiply the game's tilt with. */
    public float strength(MapleConfig c) { return ModSettings.number(c, id(), SETTINGS, "strength") / 100f; }
}
