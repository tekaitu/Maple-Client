package dev.mapleclient.core.waypoint;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Marks places in the world, seen through everything in between. Drawn with the HUD: the version adapter only says where on the
 * screen a point of the world is.
 */
public final class WaypointsMod implements MapleMod {
    private static final String EVERYWHERE = "Any distance", ALWAYS = "Always", LOOKED_AT = "When looked at";
    private static final int ICON = 12, ROW = 11;
    /** Closer than this a marker would only be in the way. */
    private static final double NEAREST = 3;
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("range", "Show up to", "How far away a waypoint can be to be shown.", EVERYWHERE, EVERYWHERE, "2000 blocks", "500 blocks", "100 blocks"),
        Setting.choice("names", "Names", "When the name and the distance are written above a marker.", ALWAYS, ALWAYS, LOOKED_AT),
        Setting.slider("size", "Size", "Size of the markers and names.", 100, 50, 200, 10, "%"),
        Setting.toggle("death", "Mark where I die", "Keeps one waypoint at the place of your last death.", true)));

    private static final class Spot {
        final Waypoint point;
        final double distance;
        Spot(Waypoint point, double distance) { this.point = point; this.distance = distance; }
    }
    private static final Comparator<Spot> FARTHEST_FIRST = new Comparator<Spot>() {
        @Override public int compare(Spot a, Spot b) { return Double.compare(b.distance, a.distance); }
    };

    private WaypointStore store;
    private boolean wasAlive;
    private final float[] at = new float[2];
    private final List<Spot> spots = new ArrayList<Spot>();

    public String id() { return "waypoints"; }
    public String name() { return "Waypoints"; }
    public String description() { return "Marks places in the world. Add and edit them on the Waypoints page."; }
    public ModCategory category() { return ModCategory.UTILITY; }
    @Override public int icon() { return Icons.PIN; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** The waypoints of the world the player is in. */
    private WaypointStore store(ModContext m) {
        if (store == null) store = new WaypointStore(m.config().folder().resolve("waypoints"));
        store.open(m.inWorld() ? m.worldId() : "");
        return store;
    }

    public List<Waypoint> points(ModContext m) { return store(m).points(); }

    // ---- in the world ------------------------------------------------------------------------------------------------------

    /** Once per tick in a world. */
    public void tick(ModContext m, boolean alive) {
        boolean died = wasAlive && !alive;
        wasAlive = alive;
        if (!died || !enabled(m.config()) || !ModSettings.bool(m.config(), id(), SETTINGS, "death")) return;
        WaypointStore store = store(m);
        Waypoint death = new Waypoint("Last death", floor(m.playerX()), floor(m.playerY()), floor(m.playerZ()), m.dimension(), 0xE5484D, true, true);
        for (int i = 0; i < store.points().size(); i++) {
            if (!store.points().get(i).death) continue;
            store.set(i, death);
            return;
        }
        if (store.writable()) store.add(death);
    }

    /** Draws the markers, the farthest first. Call before the HUD's widgets, so those stay readable. */
    public void draw(Canvas canvas, ModContext m) {
        MapleConfig c = m.config();
        if (!enabled(c) || points(m).isEmpty()) return;
        String range = ModSettings.get(c, id(), SETTINGS, "range"), dimension = m.dimension();
        double farthest = range.equals(EVERYWHERE) ? Double.MAX_VALUE : Integer.parseInt(range.substring(0, range.indexOf(' ')));
        spots.clear();
        for (Waypoint point : points(m)) {
            if (!point.shown || !point.dimension.equals(dimension)) continue;
            double distance = point.distance(m.playerX(), m.playerY(), m.playerZ());
            if (distance >= NEAREST && distance <= farthest) spots.add(new Spot(point, distance));
        }
        Collections.sort(spots, FARTHEST_FIRST);
        float scale = ModSettings.number(c, id(), SETTINGS, "size") / 100f;
        boolean always = ModSettings.get(c, id(), SETTINGS, "names").equals(ALWAYS);
        for (Spot spot : spots) {
            Waypoint point = spot.point;
            if (!m.project(point.x + 0.5, point.y + 1.5, point.z + 0.5, at)) continue;
            float dx = at[0] - m.screenWidth() / 2f, dy = at[1] - m.screenHeight() / 2f, reach = ICON * scale;
            boolean named = always || dx * dx + dy * dy <= reach * reach;
            canvas.pushTransform(at[0], at[1], scale);
            canvas.icon(point.death ? Icons.CLOSE : Icons.PIN, -ICON / 2 + 1, -ICON / 2 + 1, ICON, 0x90000000);
            canvas.icon(point.death ? Icons.CLOSE : Icons.PIN, -ICON / 2, -ICON / 2, ICON, 0xFF000000 | point.rgb);
            if (named) {
                String label = point.label((int) spot.distance);
                int width = m.text().width(label, TextStyle.HUD);
                // Above the marker, so that it does not cover the place itself.
                canvas.fill(-width / 2 - 2, -ICON / 2 - 1 - ROW, width - width / 2 + 2, -ICON / 2 - 1, 0x60000000);
                canvas.text(label, TextStyle.HUD, -width / 2, -ICON / 2 + 1 - ROW, 0xFFFFFFFF, true);
            }
            canvas.popTransform();
        }
    }

    // ---- the list ----------------------------------------------------------------------------------------------------------

    /**
     * Adds a waypoint and switches the mod on, since the player wants to see it.
     *
     * @param name     empty for a numbered one
     * @param position three whole numbers, or empty for where the player is
     * @return what to tell the player
     */
    public String add(ModContext m, String name, String position) {
        WaypointStore store = store(m);
        if (!m.inWorld()) return "Join a world first.";
        if (!store.writable()) return "The waypoints of this world could not be read, so nothing is changed.";
        if (store.points().size() >= WaypointStore.MAX) return "A world can have up to " + WaypointStore.MAX + " waypoints.";
        int[] place = place(m, position);
        if (place == null) return "Write the position as three numbers, such as 120 64 -300.";
        String title = Waypoint.clean(name).isEmpty() ? freeName(store.points()) : name;
        Waypoint point = new Waypoint(title, place[0], place[1], place[2], m.dimension(), Waypoint.COLORS[store.points().size() % Waypoint.COLORS.length], true, false);
        store.add(point);
        setEnabled(m.config(), true);
        return "Added " + point.name + ".";
    }

    private static String freeName(List<Waypoint> points) {
        for (int number = points.size() + 1; ; number++) {
            String name = "Waypoint " + number;
            boolean taken = false;
            for (Waypoint point : points) taken |= point.name.equals(name);
            if (!taken) return name;
        }
    }

    /** Null when the text is not a position. */
    private static int[] place(ModContext m, String text) {
        if (text.trim().isEmpty()) return new int[] {floor(m.playerX()), floor(m.playerY()), floor(m.playerZ())};
        String[] parts = text.trim().split("[\\s,]+");
        if (parts.length != 3) return null;
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            try { out[i] = Integer.parseInt(parts[i]); } catch (NumberFormatException wrong) { return null; }
            if (Math.abs((long) out[i]) > 30_000_000L) return null;
        }
        return out;
    }

    /** Gives a waypoint another name and place. An empty position leaves it where it is. */
    public String change(ModContext m, int index, String name, String position) {
        WaypointStore store = store(m);
        if (index < 0 || index >= store.points().size()) return "That waypoint is gone.";
        Waypoint old = store.points().get(index);
        int[] place = position.trim().isEmpty() ? new int[] {old.x, old.y, old.z} : place(m, position);
        if (place == null) return "Write the position as three numbers, such as 120 64 -300.";
        Waypoint changed = old.moved(Waypoint.clean(name).isEmpty() ? old.name : name, place[0], place[1], place[2]);
        store.set(index, changed);
        return "Changed " + changed.name + ".";
    }

    public void toggle(ModContext m, int index) {
        Waypoint point = find(m, index);
        if (point != null) store.set(index, point.shown(!point.shown));
    }

    public void nextColor(ModContext m, int index) {
        Waypoint point = find(m, index);
        if (point != null) store.set(index, point.nextColor());
    }

    public String delete(ModContext m, int index) {
        Waypoint point = find(m, index);
        if (point == null) return "That waypoint is gone.";
        store.remove(index);
        return "Deleted " + point.name + ".";
    }

    public Waypoint find(ModContext m, int index) {
        List<Waypoint> points = points(m);
        return index < 0 || index >= points.size() ? null : points.get(index);
    }

    /** Where a waypoint is, for the list. */
    public String detail(ModContext m, Waypoint point) {
        String place = point.position() + " \u00B7 " + Waypoint.dimensionName(point.dimension);
        return point.dimension.equals(m.dimension()) ? place + " \u00B7 " + Waypoint.length((int) point.distance(m.playerX(), m.playerY(), m.playerZ())) : place;
    }

    private static int floor(double value) { return (int) Math.floor(value); }
}
