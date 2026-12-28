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

/** The outer layer of player skins stands out from the body instead of being painted on a flat box. */
public final class SkinLayersMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.slider("depth", "Depth", "How far the outer layer stands out. 100% is one pixel of the skin.", 60, 30, 90, 5, "%"),
        Setting.slider("distance", "Distance", "Players further away keep the flat layer, which is faster to draw.", 24, 8, 64, 4, " blocks"),
        Setting.toggle("hand", "Own arm", "Also on your own arm in first person.", true)));

    public String id() { return "skin_layers"; }
    public String name() { return "3D Skin Layers"; }
    public String description() { return "Hair, jackets and sleeves of player skins stand out from the body."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.LAYERS; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** How far the layer stands out, in pixels of the skin. */
    public float depth(MapleConfig c) { return ModSettings.number(c, id(), SETTINGS, "depth") / 100f; }

    /** Whether a player this far from the camera is drawn with depth. */
    public boolean near(MapleConfig c, double distanceSquared) {
        double distance = ModSettings.number(c, id(), SETTINGS, "distance");
        return enabled(c) && distanceSquared <= distance * distance;
    }

    public boolean hand(MapleConfig c) { return enabled(c) && ModSettings.bool(c, id(), SETTINGS, "hand"); }

    /** Leggings lie closer to the body than the raised layer, so it stays flat under them. So does the hat layer under a worn mob head. */
    public static boolean raised(SkinShape.Part part, boolean leggings, boolean mobHead) {
        switch (part) {
            case HAT: return !mobHead;
            case JACKET: case RIGHT_PANTS: case LEFT_PANTS: return !leggings;
            default: return true;
        }
    }
}
