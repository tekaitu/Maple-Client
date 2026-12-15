package dev.cirrus.core.player;

import dev.cirrus.core.config.CirrusConfig;
import dev.cirrus.core.module.CirrusMod;
import dev.cirrus.core.module.ModCategory;
import dev.cirrus.core.render.Icons;
import dev.cirrus.core.settings.ModSettings;
import dev.cirrus.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Your name above your head. On by default. With it on you also see your own nametag while you look at yourself in third person, with
 * whatever the server shows next to your name (its rank, team prefix or suffix) and your Maple leaf in front. The Maple leaf itself is not
 * an option of this module: it is part of the client and is never switched off here. Purely local; nobody else sees any of it.
 */
public final class NametagMod implements CirrusMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("own", "Show my own nametag", "Shows your own name, with the rank or prefix your server gives you, above your head in third person. Only you see it.", true).group("Nametag")));

    public String id() { return "nametag"; }
    public String name() { return "Nametag"; }
    public String description() { return "Shows your own name above your head in third person, with your server rank and your Maple leaf. The leaf always shows."; }
    public ModCategory category() { return ModCategory.PLAYER; }
    @Override public int icon() { return Icons.SINGLEPLAYER; }
    @Override public boolean defaultEnabled() { return true; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** True when your own nametag should be drawn in third person: the module is on and its option is on. */
    public boolean showOwn(CirrusConfig c) { return enabled(c) && ModSettings.bool(c, id(), SETTINGS, "own"); }
}
