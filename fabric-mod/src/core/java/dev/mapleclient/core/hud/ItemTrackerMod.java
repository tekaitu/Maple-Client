package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ItemCount;
import dev.mapleclient.core.module.ItemKind;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What just came into or left the inventory, such as "+12 Cobblestone". In every tick the adapter tells which stacks the player carries
 * ({@link #begin}, {@link #slot} for each place, {@link #end}); names and totals are only worked out when one of them changed.
 */
public final class ItemTrackerMod extends HudMod {
    /** What the tracker needs to know about a stack of the game. Only asked for stacks it hasn't seen. */
    public interface Stacks {
        String name(Object stack);
        /** A copy to draw: the stack itself may be used up by then. */
        Object icon(Object stack);
    }

    private static final int ROW = 18, PAD = 4, GAP = 4, ICON = 16, NAME = 110;
    private static final int GAINED = 0xFF5BE37D, LOST = 0xFFFF5C5C;
    /** After joining, respawning or changing worlds the server sends the inventory anew, which is not news. */
    private static final long SETTLE_MILLIS = 2000;
    private static final List<Setting> OWN = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("gained", "Items you get", "Show what comes into your inventory.", true).group("Items"),
        Setting.toggle("lost", "Items that leave", "Show what you use, drop or put away.", true).group("Items"),
        Setting.text("ignore", "Leave out", "Names, or parts of names, that are never shown. Put commas between them.", 120, "Nothing").group("Items"),
        Setting.toggle("names", "Names", "Write the name beside the number.", true).group("Behaviour"),
        Setting.toggle("total", "How many you carry", "Add how many of it you have now.", false).group("Behaviour"),
        Setting.slider("seconds", "Time on screen", "How long a line stays after its last change.", 4, 1, 15, 1, " s").group("Behaviour"),
        Setting.slider("lines", "Lines", "The most items shown at once. The oldest makes room.", 5, 1, 10, 1, "").group("Behaviour"),
        HudColors.setting()));

    /** One line on screen. */
    private static final class Change {
        final String name;
        Object icon;
        int amount, total;
        long until;
        Change(String name) { this.name = name; }
    }
    private static final class Total { Object icon; int count; }

    // The places of the inventory as they were in the last tick.
    private Object[] stacks = new Object[48], icons = new Object[48];
    private int[] counts = new int[48];
    private String[] names = new String[48];
    private int at, places;
    private boolean changed, known;
    private Object player;
    private long settledAt;
    private Map<String, Total> totals = Collections.emptyMap();
    private final Map<String, Change> changes = new LinkedHashMap<String, Change>();
    private String ignoreText = "";
    private String[] ignored = new String[0];

    @Override public String id() { return "item_tracker"; }
    @Override public String name() { return "Item Tracker"; }
    @Override public String description() { return "Shows what you just picked up, used or dropped, and how many."; }
    @Override public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.ITEM_TRACKER; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    @Override public boolean defaultEnabled() { return false; }
    @Override public boolean startsRemoved() { return true; }
    @Override public String defaultAnchor() { return "TOP_RIGHT"; }
    /** Between the scoreboard and the corner. */
    @Override public int defaultY(int screenHeight) { return screenHeight * 7 / 10; }

    // ---- what the player carries -----------------------------------------------------------------------------------------

    /**
     * Starts a tick. If this returns false, nothing needs to be told.
     *
     * @param player the player's object, which the game replaces on joining, respawning and changing worlds
     */
    public boolean begin(MapleConfig c, Object player, boolean alive, long millis) {
        if (player == null || !visible(c)) { forget(); return false; }
        if (player != this.player || !alive) {
            forget();
            this.player = player;
            settledAt = millis + SETTLE_MILLIS;
        }
        at = 0;
        changed = false;
        return true;
    }

    private void forget() {
        if (player == null) return;
        player = null;
        known = false;
        places = 0;
        totals = Collections.emptyMap();
        changes.clear();
        Arrays.fill(stacks, null);
        Arrays.fill(icons, null);
        Arrays.fill(names, null);
    }

    /** The next place of the inventory: the game's own stack, or null and 0 when it is empty. */
    public void slot(Object stack, int count, Stacks game) {
        int i = at++;
        if (i == stacks.length) {
            stacks = Arrays.copyOf(stacks, i * 2); icons = Arrays.copyOf(icons, i * 2);
            counts = Arrays.copyOf(counts, i * 2); names = Arrays.copyOf(names, i * 2);
        }
        if (stacks[i] == stack && counts[i] == count) return;
        changed = true;
        if (stacks[i] != stack) {
            stacks[i] = stack;
            names[i] = stack == null ? null : plain(game.name(stack));
            icons[i] = stack == null ? null : game.icon(stack);
        }
        counts[i] = count;
    }

    public void end(MapleConfig c, long millis) {
        for (Iterator<Change> it = changes.values().iterator(); it.hasNext(); ) if (it.next().until <= millis) it.remove();
        if (!changed && at == places) return;
        places = at;
        Map<String, Total> now = new LinkedHashMap<String, Total>();
        for (int i = 0; i < places; i++) {
            if (stacks[i] == null || counts[i] <= 0) continue;
            Total total = now.get(names[i]);
            if (total == null) { now.put(names[i], total = new Total()); total.icon = icons[i]; }
            total.count += counts[i];
        }
        if (known && millis >= settledAt) {
            // What left first, so that a swap reads the way it happened.
            for (Map.Entry<String, Total> before : totals.entrySet()) {
                Total after = now.get(before.getKey());
                int left = after == null ? 0 : after.count;
                if (left < before.getValue().count) add(c, before.getKey(), before.getValue().icon, left - before.getValue().count, left, millis);
            }
            for (Map.Entry<String, Total> after : now.entrySet()) {
                Total before = totals.get(after.getKey());
                int had = before == null ? 0 : before.count;
                if (after.getValue().count > had) add(c, after.getKey(), after.getValue().icon, after.getValue().count - had, after.getValue().count, millis);
            }
        }
        totals = now;
        known = true;
    }

    private void add(MapleConfig c, String name, Object icon, int amount, int total, long millis) {
        Change change = changes.get(name);
        // A line that is there already changes in either direction: 5 got and 3 used are 2, whatever the options hide.
        if (change == null && !on(c, amount > 0 ? "gained" : "lost") || ignored(c, name)) return;
        if (change == null) changes.put(name, change = new Change(name));
        change.icon = icon;
        change.amount += amount;
        change.total = total;
        change.until = millis + num(c, "seconds") * 1000L;
        if (change.amount == 0 || !on(c, change.amount > 0 ? "gained" : "lost")) changes.remove(name);
        Iterator<Change> oldest = changes.values().iterator();
        for (int over = changes.size() - num(c, "lines"); over > 0; over--) { oldest.next(); oldest.remove(); }
    }

    private boolean ignored(MapleConfig c, String name) {
        String text = opt(c, "ignore");
        if (!text.equals(ignoreText)) {
            ignoreText = text;
            List<String> parts = new ArrayList<String>();
            for (String part : text.split(",")) if (!part.trim().isEmpty()) parts.add(part.trim().toLowerCase(Locale.ROOT));
            ignored = parts.toArray(new String[0]);
        }
        if (ignored.length == 0) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        for (String part : ignored) if (lower.contains(part)) return true;
        return false;
    }

    /** Without the colour codes that servers put into names. */
    private static String plain(String name) { return name.indexOf('\u00A7') < 0 ? name : name.replaceAll("\u00A7.?", ""); }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    /** The lines to show now. An example stands in while arranging and in menus. */
    private List<Change> shown(ModContext m) {
        if (!changes.isEmpty()) return new ArrayList<Change>(changes.values());
        if (m.inWorld() && !m.editing()) return Collections.emptyList();
        List<Change> out = new ArrayList<Change>(2);
        example(out, m, m.itemCount(ItemKind.ARROWS), "Arrow", 12, 28);
        example(out, m, m.itemCount(ItemKind.GOLDEN_APPLES), "Golden Apple", -1, 3);
        return out;
    }

    private void example(List<Change> out, ModContext m, ItemCount item, String name, int amount, int total) {
        if (item == null || !on(m.config(), amount > 0 ? "gained" : "lost")) return;
        Change change = new Change(name);
        change.icon = item.stack();
        change.amount = amount;
        change.total = total;
        out.add(change);
    }

    private static String amount(Change change) { return change.amount > 0 ? "+" + change.amount : Integer.toString(change.amount); }

    private String label(ModContext m, Change change) {
        MapleConfig c = m.config();
        String name = on(c, "names") ? " " + TextFit.fit(m.text(), change.name, NAME, TextStyle.HUD) : "";
        return on(c, "total") ? name + " (" + change.total + ")" : name;
    }

    /** The current changes as text, for tests that can't look at the screen. */
    public List<String> lines() {
        List<String> out = new ArrayList<String>();
        for (Change change : changes.values()) out.add(amount(change) + " " + change.name);
        return out;
    }

    /** The pictures of the current changes, for the same tests. */
    public List<Object> pictures() {
        List<Object> out = new ArrayList<Object>();
        for (Change change : changes.values()) out.add(change.icon);
        return out;
    }

    private int width(ModContext m, List<Change> shown) {
        int widest = 0;
        for (Change change : shown) widest = Math.max(widest, m.text().width(amount(change), TextStyle.HUD) + m.text().width(label(m, change), TextStyle.HUD));
        return PAD * 2 + ICON + GAP + widest;
    }

    @Override public boolean hasContent(ModContext m) { return !shown(m).isEmpty(); }
    @Override protected int baseWidth(ModContext m) { return width(m, shown(m)); }
    @Override protected int baseHeight(ModContext m) { return PAD * 2 - 2 + ROW * Math.max(1, shown(m).size()); }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        List<Change> shown = shown(m);
        if (shown.isEmpty()) return;
        MapleConfig c = m.config();
        surface(canvas, x, y, width(m, shown), PAD * 2 - 2 + ROW * shown.size(), 6, c, MapleTheme.current(c));
        boolean shadow = shadowOn(c);
        int color = textColor(c), cy = y + PAD, tx = x + PAD + ICON + GAP;
        for (Change change : shown) {
            String amount = amount(change), label = label(m, change);
            canvas.item(change.icon, x + PAD, cy);
            canvas.text(amount, TextStyle.HUD, tx, cy + 4, change.amount > 0 ? GAINED : LOST, shadow);
            if (!label.isEmpty()) canvas.text(label, TextStyle.HUD, tx + m.text().width(amount, TextStyle.HUD), cy + 4, color, shadow);
            cy += ROW;
        }
    }
}
