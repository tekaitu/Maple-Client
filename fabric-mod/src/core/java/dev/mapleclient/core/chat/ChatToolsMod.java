package dev.mapleclient.core.chat;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Shows when each chat message arrived, copies a message with a click on its time, and remembers more of the chat. */
public final class ChatToolsMod implements MapleMod {
    /** How many messages the game itself remembers. */
    public static final int VANILLA_HISTORY = 100;
    private static final String OFF = "Off", HOURS_24 = "24-hour", HOURS_12 = "12-hour";
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("time", "Timestamps", "Show when each message arrived. New messages only.", HOURS_24, OFF, HOURS_24, HOURS_12).group("Messages"),
        Setting.toggle("copy", "Click to copy", "Click a message's time, with the chat open, to copy the message.", true).requires("time", "!" + OFF).group("Messages"),
        Setting.slider("history", "History", "How many lines of chat you can scroll back. The game keeps 100.", 500, VANILLA_HISTORY, 2000, 100, "").group("Messages")));

    public String id() { return "chat_tools"; }
    public String name() { return "Chat Tools"; }
    public String description() { return "Message times, click to copy and a longer chat history."; }
    public ModCategory category() { return ModCategory.UTILITY; }
    @Override public int icon() { return Icons.CHAT; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** What to put before a message that arrives now, for example {@code [18:30]}; empty when timestamps are off. */
    public String stamp(MapleConfig c, LocalTime now) {
        String style = ModSettings.get(c, id(), SETTINGS, "time");
        if (OFF.equals(style)) return "";
        int h = now.getHour();
        String minutes = (now.getMinute() < 10 ? ":0" : ":") + now.getMinute();
        if (HOURS_12.equals(style)) return "[" + (h % 12 == 0 ? 12 : h % 12) + minutes + (h < 12 ? " AM]" : " PM]");
        return (h < 10 ? "[0" : "[") + h + minutes + "]";
    }

    public boolean copies(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "copy"); }
    public int history(MapleConfig c) { return ModSettings.number(c, id(), SETTINGS, "history"); }
}
