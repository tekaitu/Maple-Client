package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudColors;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ColorValue;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.theme.Brand;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The moving shine on enchanted items and armour. Newer versions draw it from a coloured picture, so only old ones list this. */
public final class GlintMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.toggle("show", "Show the shine", "Off makes enchanted items look like plain ones.", true),
        Setting.color("colour", "Colour", "The colour of the shine. Dark colours make it weaker.", ColorValue.hex(Brand.MAIN)).requires("show", "true")));

    public String id() { return "glint"; }
    public String name() { return "Enchantment Glint"; }
    public String description() { return "The shine on enchanted items and armour: its colour, or none at all."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.SPARKLES; }
    @Override public List<Setting> settings() { return SETTINGS; }

    public boolean shows(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "show"); }
    public int argb(MapleConfig c) { return HudColors.argb(ModSettings.get(c, id(), SETTINGS, "colour")); }
}
