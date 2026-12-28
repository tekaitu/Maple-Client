package dev.mapleclient.core.chat;

import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Shows when each chat message arrived, copies a message with a click on its time, stacks repeats, hides words and remembers more of the chat. */
public final class ChatToolsMod implements MapleMod {
    /** How many messages the game itself remembers. */
    public static final int VANILLA_HISTORY = 100;
    private static final String OFF = "Off", HOURS_24 = "24-hour", HOURS_12 = "12-hour";
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("time", "Timestamps", "Show when each message arrived. New messages only.", HOURS_24, OFF, HOURS_24, HOURS_12).group("Messages"),
        Setting.toggle("copy", "Click to copy", "Click a message's time, with the chat open, to copy the message.", true).requires("time", "!" + OFF).group("Messages"),
        Setting.slider("history", "History", "How many lines of chat you can scroll back. The game keeps 100.", 500, VANILLA_HISTORY, 2000, 100, "").group("Messages"),
        Setting.toggle("stack", "Stack repeats", "Show a message that comes several times in a row once, with a count such as (x3).", true).group("Messages"),
        Setting.toggle("open", "Keep the chat open", "Servers can close your menus, for example when a round begins. Your chat stays open while you write.", true).group("Messages"),
        Setting.toggle("slide", "Slide in", "The chat moves up smoothly when a message arrives.", false).group("Messages"),
        Setting.text("hide", "Hide messages with", "Words or phrases, with commas between them.", 200, "word, another phrase").group("Hidden messages")));

    /** The height of a line of chat, and how many seconds the chat takes to move up. */
    private static final int LINE = 9, MOST_LINES = 4;
    private static final float SLIDE_SECONDS = 0.18f;

    private float slideFrom;
    private long slideStart;
    private String last;
    private int times;
    private String hideText = "";
    private String[] hidden = {};

    public String id() { return "chat_tools"; }
    public String name() { return "Chat Tools"; }
    public String description() { return "Message times, click to copy, stacked repeats, hidden words and a longer history."; }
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

    /** Whether the chat stays open when the server closes the player's menus. */
    public boolean staysOpen(MapleConfig c) { return enabled(c) && ModSettings.bool(c, id(), SETTINGS, "open"); }

    /** Whether a message, without its formatting, has one of the player's hidden words. */
    public boolean hides(MapleConfig c, String message) {
        String text = ModSettings.get(c, id(), SETTINGS, "hide");
        if (!text.equals(hideText)) {
            List<String> words = new ArrayList<String>();
            for (String word : text.toLowerCase(Locale.ROOT).split(",")) if (!word.trim().isEmpty()) words.add(word.trim());
            hidden = words.toArray(new String[0]);
            hideText = text;
        }
        if (hidden.length == 0) return false;
        String lower = message.toLowerCase(Locale.ROOT);
        for (String word : hidden) if (lower.contains(word)) return true;
        return false;
    }

    /**
     * How many times in a row this message, without its formatting, has come, this one included.
     *
     * @param lastIsNewest whether the last message counted here is still the newest in the chat, so the two can become one
     */
    public int times(MapleConfig c, String message, boolean lastIsNewest) {
        boolean repeats = lastIsNewest && message.equals(last) && !message.trim().isEmpty() && ModSettings.bool(c, id(), SETTINGS, "stack");
        times = repeats ? times + 1 : 1;
        last = message;
        return times;
    }

    /** Call this when a message with this many lines was added at the bottom. {@code now} is in nanoseconds. */
    public void arrived(int lines, long now) {
        // Messages that come while the chat still moves add to the way that is left.
        slideFrom = Math.min(MOST_LINES * LINE, slide(now) + lines * LINE);
        slideStart = now;
    }

    /** How far below its place the chat is drawn now. */
    public float slide(MapleConfig c, long now) { return slideFrom > 0 && enabled(c) && ModSettings.bool(c, id(), SETTINGS, "slide") ? slide(now) : 0; }

    private float slide(long now) {
        if (slideFrom <= 0) return 0;
        float time = (now - slideStart) / 1e9f / SLIDE_SECONDS;
        if (time >= 1) slideFrom = 0;
        return slideFrom * (1 - Anim.easeOut(Math.max(0, time)));
    }

    /** What to put behind a message that came {@code times} times; empty for one. */
    public static String count(int times) { return times > 1 ? " (x" + times + ")" : ""; }

    public int history(MapleConfig c) { return ModSettings.number(c, id(), SETTINGS, "history"); }
}
