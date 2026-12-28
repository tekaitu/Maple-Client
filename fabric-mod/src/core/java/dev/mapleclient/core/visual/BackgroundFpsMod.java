package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Collections;
import java.util.List;

/** Draws fewer frames while the player is in another window. The game itself goes on at its usual speed. */
public final class BackgroundFpsMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.singletonList(
        Setting.slider("limit", "Frames per second", "The most frames drawn while another window is in front.", 15, 5, 60, 5, ""));

    public String id() { return "background_fps"; }
    public String name() { return "Background FPS"; }
    public String description() { return "Draws fewer frames while you are in another window, so your computer stays cool and quiet."; }
    public ModCategory category() { return ModCategory.UTILITY; }
    @Override public int icon() { return Icons.BACKGROUND_FPS; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** The frame limit to use where the game would use {@code limit}. */
    public int limit(MapleConfig c, boolean windowActive, int limit) {
        return windowActive || !enabled(c) ? limit : Math.min(limit, ModSettings.number(c, id(), SETTINGS, "limit"));
    }
}
