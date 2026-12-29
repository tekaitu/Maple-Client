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
    private static final String SERVER = "Only the server's", BOTH = "Both";
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.toggle("own", "Show my own nametag", "Shows your own name, with the rank or prefix your server gives you, above your head in third person. Only you see it.", true).group("Nametag"),
        Setting.choice("serverown", "When the server shows names itself", "Some servers draw names themselves. \"Both\" shows Maple's above the server's.", SERVER, SERVER, BOTH).requires("own", "true").group("Nametag"),
        Setting.toggle("servermark", "Maple mark on server nametags", "Puts the leaf of Maple players on the names a server draws itself.", true).group("Nametag"),
        Setting.toggle("recognizable", "Let Maple players recognize me", "Other Maple players see the leaf beside your name while you play. They never learn which server you are on. When off, Maple tells nobody that you use it, and you still see the leaf of others.", true).group("Privacy")));

    @Override public String id() { return "nametag"; }
    @Override public String name() { return "Nametag"; }
    @Override public String description() {
        return "Shows the Maple leaf beside the names of players who use Maple now, and your own nametag in third person.";
    }
    @Override public ModCategory category() { return ModCategory.PLAYER; }
    @Override public int icon() { return Icons.TAG; }
    @Override public boolean defaultEnabled() { return true; }
    @Override public boolean isCoreProtected() { return true; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** Whether you want to see your own nametag in third person. */
    public boolean showOwn(MapleConfig c) { return enabled(c) && ModSettings.bool(c, id(), SETTINGS, "own"); }

    /**
     * Whether Maple shows your own nametag now, in third person.
     *
     * @param hidden whether the server keeps Minecraft from showing it to anybody
     * @param drawn whether the server draws your name above your head itself
     */
    public boolean showOwn(MapleConfig c, boolean hidden, boolean drawn) {
        return showOwn(c) && (!hidden && !drawn || BOTH.equals(ModSettings.get(c, id(), SETTINGS, "serverown")));
    }

    /** Whether names drawn by the server get the mark of the Maple player they belong to. */
    public boolean marksServerNames(MapleConfig c) { return enabled(c) && ModSettings.bool(c, id(), SETTINGS, "servermark"); }

    /** Whether other Maple players may see that this player uses Maple. */
    public boolean recognizable(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "recognizable"); }
}
