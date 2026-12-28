package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Collections;
import java.util.List;

/** Keeps a part of the last picture of the world in the next one, so that movement leaves a short trail. */
public final class MotionBlurMod implements MapleMod {
    /** The strength is what is left of a picture after this time, whatever the frame rate. */
    private static final double FRAME = 1 / 60.0;
    /** After a longer break, such as a loading screen, the last picture has nothing to do with this one. */
    private static final double BREAK = 0.25;
    private static final List<Setting> SETTINGS = Collections.singletonList(
        Setting.slider("strength", "Strength", "How long the trail stays. The frame rate does not change it.", 50, 10, 90, 5, "%"));

    private long last;

    public String id() { return "motion_blur"; }
    public String name() { return "Motion Blur"; }
    public String description() { return "Leaves a soft trail behind movement. The HUD and menus stay sharp."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.MOTION; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** Call once for each picture. How much of the last one stays in this one, from 0 to below 1. */
    public float keep(MapleConfig c, long nanos) {
        double seconds = (nanos - last) / 1e9;
        last = nanos;
        if (seconds <= 0 || seconds > BREAK) return 0;
        return (float) Math.pow(ModSettings.number(c, id(), SETTINGS, "strength") / 100.0, seconds / FRAME);
    }
}
