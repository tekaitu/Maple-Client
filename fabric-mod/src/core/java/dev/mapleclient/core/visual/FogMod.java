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

/** Thins the fog that hides the edge of the loaded world. The adapters leave fog that is part of the game alone: water, lava, powder
 * snow, blindness and darkness. */
public final class FogMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.slider("amount", "Distance fog", "How much of the fog in the distance is left. 0% removes it.", 0, 0, 100, 10, "%"),
        Setting.toggle("thick", "Thin Nether fog too", "Does the same to the closer fog of places such as the Nether. Some servers may not allow it.", false)));

    public String id() { return "fog"; }
    public String name() { return "Fog"; }
    public String description() { return "Clears the fog in the distance. Water, lava and blindness stay as they are."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.CLOUD; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** Farther than anything the game draws. */
    private static final float NONE = 1.0e6f;

    /** Whether fog that is closer than the edge of the world is thinned as well. */
    public boolean thick(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "thick"); }

    /** Where fog begins instead of at {@code start}: closer to its end the less of it is left. */
    public float start(MapleConfig c, float start, float end) {
        float amount = amount(c);
        return amount == 0 ? NONE : end - (end - start) * amount;
    }

    /** Where the world disappears in fog, instead of at {@code end}. */
    public float end(MapleConfig c, float end) { return amount(c) == 0 ? NONE * 2 : end; }

    private float amount(MapleConfig c) { return ModSettings.number(c, id(), SETTINGS, "amount") / 100f; }
}
