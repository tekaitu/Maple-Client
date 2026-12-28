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

/** Shows another name in place of the player's own, on this screen only. The server and other players see the real one. */
public final class NickHiderMod implements MapleMod {
    private static final String NOBODY = "You";
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.text("name", "Shown name", "What stands in place of your name. Only you, and whoever sees your screen, see it.", 24, NOBODY),
        Setting.toggle("chat", "In chat", "Hide your name in chat messages too.", true)));

    public String id() { return "nick_hider"; }
    public String name() { return "Nick Hider"; }
    public String description() { return "Hides your name on your own screen, for streams and recordings."; }
    public ModCategory category() { return ModCategory.PLAYER; }
    @Override public int icon() { return Icons.EYE_OFF; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** The name to show for the player. */
    public String shown(MapleConfig c, String own) {
        if (!enabled(c)) return own;
        String name = ModSettings.get(c, id(), SETTINGS, "name").trim();
        return name.isEmpty() ? NOBODY : name;
    }

    /** What chat messages show for the player's name: their own name when it is not hidden there. */
    public String shownInChat(MapleConfig c, String own) { return enabled(c) && ModSettings.bool(c, id(), SETTINGS, "chat") ? shown(c, own) : own; }

    /**
     * The text with the player's name replaced wherever it stands as a word of its own, in any case. Formatting codes such as
     * {@code §a} directly before a name are not part of the word. Returns the same object when nothing changes.
     */
    public static String replace(String text, String own, String shown) {
        if (text == null || own == null || own.isEmpty() || own.equals(shown)) return text;
        StringBuilder out = null;
        int from = 0;
        for (int at = 0; at + own.length() <= text.length(); at++) {
            if (!text.regionMatches(true, at, own, 0, own.length()) || !startsWord(text, at)
                || at + own.length() < text.length() && inName(text.charAt(at + own.length()))) continue;
            if (out == null) out = new StringBuilder();
            out.append(text, from, at).append(shown);
            from = at + own.length();
            at = from - 1;
        }
        return out == null ? text : out.append(text, from, text.length()).toString();
    }

    private static boolean startsWord(String text, int at) {
        return at == 0 || !inName(text.charAt(at - 1)) || at > 1 && text.charAt(at - 2) == '\u00A7';
    }

    private static boolean inName(char ch) { return ch >= '0' && ch <= '9' || ch >= 'a' && ch <= 'z' || ch >= 'A' && ch <= 'Z' || ch == '_'; }
}
