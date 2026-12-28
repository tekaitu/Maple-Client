package dev.mapleclient.core.pack;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Puts the packs on the left of the game's own resource pack screen in the order the player likes. The chosen packs stay as they are. */
public final class PackOrganizerMod implements MapleMod {
    /** What the organizer needs to know about a pack of the game. */
    public interface Packs<T> {
        String name(T pack);
        /** When its file was last written, in milliseconds, or 0 if it has none. */
        long time(T pack);
    }

    private static final String A_TO_Z = "A to Z", Z_TO_A = "Z to A", NEWEST = "Newest", OLDEST = "Oldest";
    private static final List<Setting> SETTINGS = Collections.singletonList(
        Setting.choice("order", "Order", "How the packs you can choose from are sorted. The button on the resource pack screen changes this too.",
            NEWEST, A_TO_Z, Z_TO_A, NEWEST, OLDEST));

    private final boolean search;

    /** @param search whether this version's resource pack screen lacks a search field, so that Maple adds one */
    public PackOrganizerMod(boolean search) { this.search = search; }

    public String id() { return "pack_organizer"; }
    public String name() { return "Pack Organizer"; }
    public String description() {
        return search ? "Sorts your resource packs and lets you search them, on the game's own screen."
            : "Sorts your resource packs on the game's own screen.";
    }
    public ModCategory category() { return ModCategory.UTILITY; }
    @Override public int icon() { return Icons.PACK_ORGANIZER; }
    @Override public List<Setting> settings() { return SETTINGS; }

    private String order(MapleConfig c) { return ModSettings.get(c, id(), SETTINGS, "order"); }

    /** What the button on the resource pack screen says. */
    public String button(MapleConfig c) { return "Sort: " + order(c); }

    /** The button was pressed. */
    public void next(MapleConfig c) {
        Setting order = SETTINGS.get(0);
        List<String> all = order.choices();
        ModSettings.set(c, id(), order, all.get((all.indexOf(order(c)) + 1) % all.size()));
    }

    /** The packs in the chosen order; as they were if the mod is off. */
    public <T> List<T> sorted(MapleConfig c, Collection<T> packs, Packs<T> game) {
        if (!enabled(c)) return new ArrayList<T>(packs);
        String order = order(c);
        final boolean byTime = order.equals(NEWEST) || order.equals(OLDEST), backwards = order.equals(NEWEST) || order.equals(Z_TO_A);
        // Names and times are read once per pack, not once per comparison: a time means asking the disk.
        List<Item<T>> items = new ArrayList<Item<T>>(packs.size());
        for (T pack : packs) items.add(new Item<T>(pack, plain(game.name(pack)), byTime ? game.time(pack) : 0));
        Collections.sort(items, new Comparator<Item<T>>() {
            @Override public int compare(Item<T> a, Item<T> b) {
                int by = byTime ? Long.compare(a.time, b.time) : compareNames(a.name, b.name);
                if (by != 0) return backwards ? -by : by;
                return byTime ? compareNames(a.name, b.name) : 0;
            }
        });
        List<T> out = new ArrayList<T>(items.size());
        for (Item<T> item : items) out.add(item.pack);
        return out;
    }

    /** Whether a pack called {@code name} is one the player searches for. */
    public static boolean matches(String name, String search) {
        String query = search.trim().toLowerCase(Locale.ROOT);
        return query.isEmpty() || name.replaceAll("\u00A7.", "").toLowerCase(Locale.ROOT).contains(query);
    }

    private static final class Item<T> {
        final T pack; final String name; final long time;
        Item(T pack, String name, long time) { this.pack = pack; this.name = name; this.time = time; }
    }

    /** Pack makers put colour codes and signs such as "!" in front to get to the top. A name of nothing else is kept. */
    private static String plain(String name) {
        String text = name.replaceAll("\u00A7.", "").toLowerCase(Locale.ROOT);
        for (int i = 0; i < text.length(); i++) if (Character.isLetterOrDigit(text.charAt(i))) return text.substring(i);
        return text;
    }

    /** Like a person would sort them: "Pack 2" before "Pack 10". */
    static int compareNames(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i), y = b.charAt(j);
            if (digit(x) && digit(y)) {
                int endA = i, endB = j;
                while (endA < a.length() && digit(a.charAt(endA))) endA++;
                while (endB < b.length() && digit(b.charAt(endB))) endB++;
                while (i < endA - 1 && a.charAt(i) == '0') i++;
                while (j < endB - 1 && b.charAt(j) == '0') j++;
                if (endA - i != endB - j) return endA - i - (endB - j);
                for (; i < endA; i++, j++) if (a.charAt(i) != b.charAt(j)) return a.charAt(i) - b.charAt(j);
            } else {
                if (x != y) return x - y;
                i++; j++;
            }
        }
        return (a.length() - i) - (b.length() - j);
    }

    private static boolean digit(char c) { return c >= '0' && c <= '9'; }
}
