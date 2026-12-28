package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudColors;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ColorValue;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.theme.Brand;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The lines around the block the player looks at. Only their look changes, never which block or from how far. */
public final class BlockOutlineMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.toggle("show", "Show outline", "Off removes the lines.", true),
        HudColors.setting("Colour", "The colour of the lines.", "#000000").requires("show", "true"),
        Setting.slider("opacity", "Opacity", "How solid the lines are. The game's own are at 40%.", 40, 10, 100, 5, "%").requires("show", "true"),
        Setting.slider("width", "Line width", "How thick the lines are.", 2, 1, 10, 1, "px").requires("show", "true"),
        Setting.toggle("fill", "Fill the sides", "Tints the whole block, also without the lines.", false),
        Setting.color("fillcolor", "Fill colour", "The colour of the sides.", ColorValue.hex(Brand.MAIN)).requires("fill", "true"),
        Setting.slider("fillopacity", "Fill opacity", "How solid the sides are.", 20, 5, 100, 5, "%").requires("fill", "true")));

    public String id() { return "block_outline"; }
    public String name() { return "Block Outline"; }
    public String description() { return "The lines around the block you look at: colour, width, filled sides, or none at all."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.OUTLINE; }
    @Override public List<Setting> settings() { return SETTINGS; }

    public boolean shows(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "show"); }
    public int width(MapleConfig c) { return ModSettings.number(c, id(), SETTINGS, "width"); }

    /** The line colour with its opacity. */
    public int argb(MapleConfig c) { return color(c, "color", "opacity"); }

    /** The colour of the sides with its opacity, or 0 when they are not filled. */
    public int fill(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "fill") ? color(c, "fillcolor", "fillopacity") : 0; }

    private int color(MapleConfig c, String color, String opacity) {
        return Colors.withAlpha(HudColors.argb(ModSettings.get(c, id(), SETTINGS, color)), Math.round(255 * ModSettings.number(c, id(), SETTINGS, opacity) / 100f));
    }
}
