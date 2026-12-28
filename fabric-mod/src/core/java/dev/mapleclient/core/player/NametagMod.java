package dev.mapleclient.core.player;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Controls the Maple player nametag badge and optional third-person own-nametag rendering.
 */
public final class NametagMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.toggle("own", "Show my own nametag", "Shows your own name, with the rank or prefix your server gives you, above your head in third person. Only you see it.", true).group("Nametag")));

    private final boolean leaf;

    public NametagMod() { this(true); }

    /** @param leaf whether this Minecraft version knows which players use Maple and can mark their names */
    public NametagMod(boolean leaf) { this.leaf = leaf; }

    @Override public String id() { return "nametag"; }
    @Override public String name() { return "Nametag"; }
    @Override public String description() {
        return leaf ? "Shows the Maple leaf beside Maple players' names and your own nametag in third person." : "Shows your own nametag in third person.";
    }
    @Override public ModCategory category() { return ModCategory.PLAYER; }
    @Override public int icon() { return Icons.SINGLEPLAYER; }
    @Override public boolean defaultEnabled() { return true; }
    @Override public boolean isCoreProtected() { return true; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** Whether your own nametag is drawn in third person. */
    public boolean showOwn(MapleConfig c) { return enabled(c) && ModSettings.bool(c, id(), SETTINGS, "own"); }
}
