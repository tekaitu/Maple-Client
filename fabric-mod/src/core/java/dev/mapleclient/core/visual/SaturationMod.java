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

/** How strong the colours of the finished world picture are. The steps match the effects that come with the mod for newer versions. */
public final class SaturationMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.slider("amount", "Colour", "100% is the game's own look, 0% is black and white.", 125, 0, 200, 25, "%")));

    public String id() { return "colour_saturation"; }
    public String name() { return "Colour Saturation"; }
    public String description() { return "Makes the colours of the world stronger or weaker. The HUD and menus keep theirs."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.DROPLET; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** In percent; 100 needs no work at all. */
    public int percent(MapleConfig c) { return ModSettings.number(c, id(), SETTINGS, "amount"); }
}
