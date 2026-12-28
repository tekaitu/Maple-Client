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

/** Leaves out small things that hide what matters. They are only not drawn: arrows can still be picked up and heads still block the way. */
public final class LessClutterMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("stuck", "Hide arrows in players", "Arrows that stick in players after a hit.", true),
        Setting.toggle("ground", "Hide arrows in the ground", "Arrows that have landed. You can still pick them up.", false),
        Setting.toggle("heads", "Hide placed heads", "Heads that stand on blocks or hang on walls. You still can't walk through them.", false)));

    public String id() { return "less_clutter"; }
    public String name() { return "Less Clutter"; }
    public String description() { return "Hides arrows that stick in players, and if you like also landed arrows and placed heads."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.LESS_CLUTTER; }
    @Override public List<Setting> settings() { return SETTINGS; }

    public boolean hidesStuckArrows(MapleConfig c) { return hides(c, "stuck"); }
    public boolean hidesLandedArrows(MapleConfig c) { return hides(c, "ground"); }
    public boolean hidesHeads(MapleConfig c) { return hides(c, "heads"); }

    private boolean hides(MapleConfig c, String what) { return enabled(c) && ModSettings.bool(c, id(), SETTINGS, what); }
}
