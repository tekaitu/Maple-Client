package dev.mapleclient.core.waypoint;

import dev.mapleclient.core.log.CoreLog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** The waypoints of the world the player is in. Each world and server has a small text file of its own, read once and written on every change. */
final class WaypointStore {
    static final int MAX = 200;
    private static final String HEADER = "maple-waypoints 1";

    private final Path dir;
    private String world = "";
    private List<Waypoint> points = new ArrayList<Waypoint>();
    private boolean writable;

    WaypointStore(Path dir) { this.dir = dir; }

    /** Goes to the waypoints of a world, or to none for an empty name. Cheap when it is the same one. */
    void open(String next) {
        if (next.equals(world)) return;
        world = next;
        points = new ArrayList<Waypoint>();
        writable = !next.isEmpty();
        Path file = file();
        if (!writable || !Files.exists(file)) return;
        try {
            for (String line : new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\n")) {
                Waypoint point = line.startsWith("#") ? null : Waypoint.fromLine(line.replace("\r", ""));
                if (point != null && points.size() < MAX) points.add(point);
            }
        } catch (IOException failed) {
            // Writing now would replace what could not be read.
            writable = false;
            CoreLog.warn("The waypoints of this world could not be read", failed);
        }
    }

    /** Readable for a person who looks into the folder, and different for every world. */
    private Path file() {
        String readable = world.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9.]+", "-");
        return dir.resolve((readable.length() > 40 ? readable.substring(0, 40) : readable) + "-" + Integer.toHexString(world.hashCode()) + ".txt");
    }

    List<Waypoint> points() { return Collections.unmodifiableList(points); }
    boolean writable() { return writable; }

    void add(Waypoint point) { points.add(point); save(); }
    void set(int index, Waypoint point) { points.set(index, point); save(); }
    void remove(int index) { points.remove(index); save(); }

    private void save() {
        if (!writable) return;
        StringBuilder text = new StringBuilder("# " + HEADER + "\n# " + world.replace('\n', ' ') + "\n");
        for (Waypoint point : points) text.append(point.toLine()).append('\n');
        try {
            Files.createDirectories(dir);
            Path target = file(), temp = target.resolveSibling(target.getFileName() + ".tmp");
            Files.write(temp, text.toString().getBytes(StandardCharsets.UTF_8));
            try { Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING); }
        } catch (IOException failed) { CoreLog.warn("The waypoints could not be saved", failed); }
    }
}
