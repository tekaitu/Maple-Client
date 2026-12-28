package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The held item moves as it did in older versions. Only the player's own view changes; damage, cooldown and blocking stay the game's. */
public final class ClassicPvpMod implements MapleMod {
    private final boolean shields;
    private final List<Setting> settings;

    /** @param shields whether this version has shields and an attack cooldown */
    public ClassicPvpMod(boolean shields) {
        this.shields = shields;
        List<Setting> list = new ArrayList<Setting>();
        list.add(Setting.toggle("steady", "Steady item", shields ? "The item in your hand does not sink after a hit. The attack cooldown itself stays."
            : "The item in your hand does not sink each time it wears off.", true));
        list.add(Setting.toggle("swing", "Block hits", "Your arm finishes its swing when you block, eat or draw a bow right after a hit.", true));
        if (shields) list.add(Setting.toggle("sword", "Block with the sword",
            "While you hold a sword, your shield is out of sight and the sword shows that you block. Others still see the shield.", true));
        settings = Collections.unmodifiableList(list);
    }

    public String id() { return "classic_pvp"; }
    public String name() { return "Classic PvP"; }
    public String description() { return "The item in your hand moves as it did in older versions."; }
    public ModCategory category() { return ModCategory.COMBAT; }
    @Override public int icon() { return Icons.SWORDS; }
    @Override public List<Setting> settings() { return settings; }

    public boolean steady(MapleConfig c) { return is(c, "steady"); }
    public boolean swings(MapleConfig c) { return is(c, "swing"); }
    public boolean swordBlocks(MapleConfig c) { return shields && is(c, "sword"); }
    private boolean is(MapleConfig c, String key) { return enabled(c) && ModSettings.bool(c, id(), settings, key); }
}
