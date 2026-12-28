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

/** Makes potions easy to find in the hotbar and in chests: the shine that newer versions took away, and their own colour behind them. */
public final class ShinyPotionsMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.toggle("shine", "Shine", "Potions with an effect shine like enchanted items.", true),
        Setting.toggle("colour", "Colour behind", "Fills the slot with the colour of the potion.", true),
        Setting.slider("strength", "Strength", "How strong the colour behind the potion is.", 45, 10, 100, 5, "%").requires("colour", "true")));

    public String id() { return "shiny_potions"; }
    public String name() { return "Shiny Potions"; }
    public String description() { return "Potions shine and have their colour behind them, so you find the right one faster."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.POTION; }
    @Override public List<Setting> settings() { return SETTINGS; }

    public boolean shines(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "shine"); }

    /** What to fill a slot with for a potion of this colour; 0 for nothing. */
    public int behind(MapleConfig c, int rgb) {
        if (!enabled(c) || !ModSettings.bool(c, id(), SETTINGS, "colour")) return 0;
        return Math.round(ModSettings.number(c, id(), SETTINGS, "strength") * 2.55f) << 24 | rgb & 0xFFFFFF;
    }

    /** Fills the 16 by 16 units of an item, with soft corners. */
    public static void fill(Filler filler, int x, int y, int argb) {
        filler.fill(x + 1, y, x + 15, y + 16, argb);
        filler.fill(x, y + 1, x + 1, y + 15, argb);
        filler.fill(x + 15, y + 1, x + 16, y + 15, argb);
    }

    public interface Filler { void fill(int x0, int y0, int x1, int y1, int argb); }
}
