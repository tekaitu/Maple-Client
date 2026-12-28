package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ready-made HUD layouts. A layout decides which widgets are shown and where; how they look (colours, format, scale) stays as the
 * player set it, and a locked widget is left alone. Places are worked out for the current screen and the widgets' real sizes, so
 * nothing overlaps; on a screen too small for everything the last widgets stay in the widget list.
 */
public final class HudPresets {
    private static final int MARGIN = 8, GAP = 4;
    /** Clear of the boss bar at the top and of the hotbar, hearts and item name at the bottom. */
    private static final int CENTER_TOP = 24, CENTER_BOTTOM = 64;

    /** The widgets along one edge, from the corner inwards. */
    private static final class Column {
        final String side;
        final boolean bottom;
        final List<String> ids;
        Column(String side, boolean bottom, String... ids) { this.side = side; this.bottom = bottom; this.ids = Arrays.asList(ids); }
    }

    private static final Map<String, List<Column>> LAYOUTS = new HashMap<String, List<Column>>();
    static {
        LAYOUTS.put("minimal", Arrays.asList(new Column("LEFT", false, "fps", "coordinates")));
        LAYOUTS.put("pvp", Arrays.asList(
            new Column("LEFT", true, "keystrokes"),
            new Column("CENTER", true, "cps"),
            new Column("RIGHT", false, "armor_status", "potion_effects"),
            new Column("LEFT", false, "fps", "ping", "combo", "reach")));
        LAYOUTS.put("exploration", Arrays.asList(
            new Column("CENTER", false, "direction"),
            new Column("RIGHT", false, "armor_status", "potion_effects"),
            new Column("LEFT", false, "coordinates", "clock", "day", "speed", "fps")));
    }

    private HudPresets() { }

    /** The state of every widget, to return to after trying a layout. */
    public static final class Snapshot {
        private final Map<String, Boolean> enabled = new HashMap<String, Boolean>();
        private final Map<String, String> keys;

        public Snapshot(List<HudElement> all, MapleConfig config) {
            for (HudElement e : all) enabled.put(e.id(), e.enabled(config));
            keys = config.snapshot(Snapshot::hudKey);
        }

        public void restore(List<HudElement> all, MapleConfig config) {
            for (HudElement e : all) {
                Boolean was = enabled.get(e.id());
                if (was != null) e.setEnabled(config, was);
            }
            config.replace(Snapshot::hudKey, keys);
        }

        private static boolean hudKey(String key) { return key.startsWith("hud."); }
    }

    /** Applies {@code default} or one of the other layouts; returns false, changing nothing, when there is none by that name. */
    public static boolean apply(String name, List<HudElement> all, MapleConfig config, int screenWidth, int screenHeight) {
        List<Column> columns = name.equals("default") ? Collections.<Column>emptyList() : LAYOUTS.get(name);
        if (columns == null) return false;
        for (HudElement e : all) {
            if (locked(e, config)) continue;
            boolean show = columns.isEmpty() && !e.startsRemoved();
            HudLinks.unlink(e, all, config);
            e.setEnabled(config, show);
            e.setRemoved(config, !show);
            if (columns.isEmpty()) HudLayout.resetPosition(e, config, screenWidth, screenHeight);
        }
        for (Column column : columns) place(column, all, config, screenWidth, screenHeight);
        return true;
    }

    private static boolean locked(HudElement e, MapleConfig config) { return !e.removed(config) && HudLayout.isLocked(e, config); }

    private static void place(Column column, List<HudElement> all, MapleConfig config, int screenWidth, int screenHeight) {
        boolean center = column.side.equals("CENTER");
        int edge = !center ? MARGIN : column.bottom ? CENTER_BOTTOM : CENTER_TOP;
        for (String id : column.ids) {
            HudElement e = find(all, id);
            if (e == null || locked(e, config)) continue;
            int w = e.width(), h = e.height();
            int x = column.side.equals("LEFT") ? MARGIN : center ? (screenWidth - w) / 2 : screenWidth - w - MARGIN;
            int y = edge;
            // Step past whatever is already there.
            for (int i = 0; i < all.size() && y + h <= screenHeight; i++) {
                HudElement other = all.get(i);
                if (other == e || other.removed(config)) continue;
                int ox = other.x(config, screenWidth), oy = other.y(config, screenHeight);
                int top = column.bottom ? screenHeight - y - h : y;
                if (x >= ox + other.width() || ox >= x + w || top >= oy + other.height() || oy >= top + h) continue;
                y = (column.bottom ? screenHeight - oy : oy + other.height()) + GAP;
                i = -1;
            }
            if (y + h > screenHeight || x < 0) continue;
            HudLayout.restore(e, config);
            e.setPosition(config, x, column.bottom ? screenHeight - y - h : y, screenWidth, screenHeight);
            edge = y + h + GAP;
        }
    }

    private static HudElement find(List<HudElement> all, String id) {
        for (HudElement e : all) if (e.id().equals(id)) return e;
        return null;
    }
}
