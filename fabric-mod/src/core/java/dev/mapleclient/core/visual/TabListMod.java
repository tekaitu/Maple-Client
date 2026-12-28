package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.PingMod;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The list of players shown while the Tab key is held. */
public final class TabListMod implements MapleMod {
    private static final String NUMBER = "Number", BARS = "Bars", HIDDEN = "Hidden";
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.choice("ping", "Ping", "A number in milliseconds, the game's bars, or nothing.", NUMBER, NUMBER, BARS, HIDDEN),
        Setting.toggle("colour", "Colour by ping", "Green when low, yellow, orange, red when high.", true).requires("ping", NUMBER),
        Setting.toggle("header", "Text above", "The server's text above the players.", true),
        Setting.toggle("footer", "Text below", "The server's text below the players.", true)));

    public String id() { return "tab_list"; }
    public String name() { return "Tab List"; }
    public String description() { return "Shows everyone's ping as a number in the player list, and can hide the text above and below it."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.PLAYERS; }
    @Override public List<Setting> settings() { return SETTINGS; }

    private String ping(MapleConfig c) { return ModSettings.get(c, id(), SETTINGS, "ping"); }

    public boolean bars(MapleConfig c) { return BARS.equals(ping(c)); }

    /** The text in place of the bars; empty for none. */
    public String text(MapleConfig c, int ms) { return !NUMBER.equals(ping(c)) ? "" : ms < 0 ? "?" : Integer.toString(Math.min(ms, 9999)); }

    public int color(MapleConfig c, int ms) {
        return ms >= 0 && ModSettings.bool(c, id(), SETTINGS, "colour") ? PingMod.latencyColor(ms) : 0xFFFFFFFF;
    }

    /** How much room each player's row keeps for the ping: four digits, or a little space when there is none. */
    public int room(MapleConfig c, int vanilla) { return bars(c) ? vanilla : NUMBER.equals(ping(c)) ? 28 : 3; }

    public boolean header(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "header"); }
    public boolean footer(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "footer"); }
}
