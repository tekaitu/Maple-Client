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

/** The large title and subtitle a server or a command shows in the middle of the screen. */
public final class TitlesMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.toggle("show", "Show titles", "Off hides them. Some servers use titles to tell you what to do.", true),
        Setting.slider("size", "Size", "100% is the game's own size.", 60, 20, 100, 5, "%").requires("show", "true"),
        Setting.toggle("fit", "Fit the screen", "Shrinks a long title further, so its ends are not cut off.", true).requires("show", "true")));

    public String id() { return "titles"; }
    public String name() { return "Titles"; }
    public String description() { return "Makes the big text in the middle of the screen smaller, or hides it."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.TITLE; }
    @Override public List<Setting> settings() { return SETTINGS; }

    public boolean shows(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "show"); }

    /**
     * What to multiply the game's size of both lines with.
     *
     * @param width how wide the wider line is at the game's own size
     */
    public float scale(MapleConfig c, int width, int screenWidth) {
        float size = ModSettings.number(c, id(), SETTINGS, "size") / 100f, room = screenWidth - 16;
        return ModSettings.bool(c, id(), SETTINGS, "fit") && width * size > room ? Math.max(0.1f, room / width) : size;
    }
}
