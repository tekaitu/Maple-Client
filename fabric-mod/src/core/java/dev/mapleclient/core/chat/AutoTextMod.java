package dev.mapleclient.core.chat;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Saved messages and commands, each sent by a press of its own key. Nothing is ever sent without a press. */
public final class AutoTextMod implements MapleMod {
    /** How many messages can be saved; each has a key {@code key.maple.auto_text_1} and so on. */
    public static final int MESSAGES = 5;
    /** The longest message every supported version accepts. */
    private static final int LONGEST = 100;
    /** Servers remove players who send faster than this for a while. */
    private static final long PAUSE_NANOS = 1_000_000_000L;
    private static final String[] EXAMPLES = {"gg", "/spawn", "Good luck!", "/home", "On my way"};
    private static final List<Setting> SETTINGS = settingsList();

    private boolean sent;
    private long sentAt;

    private static List<Setting> settingsList() {
        List<Setting> list = new ArrayList<Setting>();
        for (int i = 1; i <= MESSAGES; i++)
            list.add(Setting.text("text" + i, "Message " + i, "Sent by the key \"Auto Text: message " + i + "\", which you choose under Key binds.", LONGEST, EXAMPLES[i - 1]).group("Messages"));
        return Collections.unmodifiableList(list);
    }

    public String id() { return "auto_text"; }
    public String name() { return "Auto Text"; }
    public String description() { return "Sends a saved message or command when you press its key."; }
    public ModCategory category() { return ModCategory.UTILITY; }
    @Override public int icon() { return Icons.SEND; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /**
     * The key of a message was pressed.
     *
     * @param index from 0
     * @return what to send, a command when it starts with a slash, or null for nothing: no message saved, or the last one was sent less than a second ago
     */
    public String pressed(MapleConfig c, int index, long now) {
        if (!enabled(c)) return null;
        String text = clean(ModSettings.get(c, id(), SETTINGS, "text" + (index + 1)));
        if (text.isEmpty() || text.equals("/") || sent && now - sentAt < PAUSE_NANOS) return null;
        sent = true;
        sentAt = now;
        return text;
    }

    /** Servers disconnect a player who sends a formatting sign or a control character. */
    private static String clean(String text) {
        StringBuilder out = new StringBuilder();
        for (char ch : text.toCharArray()) if (ch >= ' ' && ch != '\u00A7' && ch != 127) out.append(ch);
        return out.toString().trim();
    }
}
