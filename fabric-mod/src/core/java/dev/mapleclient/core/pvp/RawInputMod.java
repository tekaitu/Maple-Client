package dev.mapleclient.core.pvp;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Uses unaccelerated mouse movement. */
public final class RawInputMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList());

    public String id() { return "raw_input"; }
    public String name() { return "Raw Mouse Input"; }
    public String description() { return "Uses unaccelerated mouse movement."; }
    public ModCategory category() { return ModCategory.PLAYER; }
    @Override public int icon() { return Icons.MOUSE; }
    @Override public List<Setting> settings() { return SETTINGS; }
}
