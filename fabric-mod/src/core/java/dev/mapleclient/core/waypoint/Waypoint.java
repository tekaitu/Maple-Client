package dev.mapleclient.core.waypoint;

import java.util.Locale;

/** A place the player wants to find again. Immutable. */
public final class Waypoint {
    static final int MAX_NAME = 32;
    /** The colours a waypoint can have, in the order the menu goes through them. */
    static final int[] COLORS = {0xE25303, 0x3FB950, 0x3B9EFF, 0xF2C037, 0xE5484D, 0xA56EFF, 0x2EC4B6, 0xFFFFFF};

    public final String name, dimension;
    public final int x, y, z, rgb;
    /** Whether it is drawn in the world; a hidden one stays in the list. */
    public final boolean shown;
    /** Set by the game when the player died there. There is one per world, and the next one takes its place. */
    public final boolean death;

    // What is written next to it, kept until the distance changes.
    private int labelDistance = -1;
    private String label = "";

    Waypoint(String name, int x, int y, int z, String dimension, int rgb, boolean shown, boolean death) {
        String clean = clean(name);
        this.name = clean.isEmpty() ? "Waypoint" : clean;
        this.x = x; this.y = y; this.z = z; this.dimension = dimension; this.rgb = rgb & 0xFFFFFF; this.shown = shown; this.death = death;
    }

    static String clean(String name) {
        StringBuilder out = new StringBuilder();
        for (char ch : name.toCharArray()) out.append(ch < ' ' || ch == '\u00A7' ? ' ' : ch);
        String text = out.toString().trim();
        return text.length() > MAX_NAME ? text.substring(0, MAX_NAME).trim() : text;
    }

    Waypoint moved(String newName, int newX, int newY, int newZ) { return new Waypoint(newName, newX, newY, newZ, dimension, rgb, shown, false); }
    Waypoint shown(boolean value) { return new Waypoint(name, x, y, z, dimension, rgb, value, death); }

    Waypoint nextColor() {
        int at = 0;
        while (at < COLORS.length && COLORS[at] != rgb) at++;
        return new Waypoint(name, x, y, z, dimension, COLORS[(at + 1) % COLORS.length], shown, death);
    }

    public String position() { return x + " " + y + " " + z; }

    double distance(double px, double py, double pz) {
        double dx = x + 0.5 - px, dy = y - py, dz = z + 0.5 - pz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The name with the distance behind it. */
    String label(int distance) {
        if (distance != labelDistance) {
            labelDistance = distance;
            label = name + "  " + length(distance);
        }
        return label;
    }

    static String length(int blocks) { return blocks < 1000 ? blocks + " m" : blocks / 1000 + "." + blocks % 1000 / 100 + " km"; }

    /** {@code minecraft:the_nether} as a player would say it. */
    static String dimensionName(String id) {
        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ').trim();
        if (path.startsWith("the ")) path = path.substring(4);
        return path.isEmpty() ? "Unknown" : path.substring(0, 1).toUpperCase(Locale.ROOT) + path.substring(1);
    }

    String toLine() { return name + "\t" + x + "\t" + y + "\t" + z + "\t" + dimension + "\t" + Integer.toHexString(rgb) + "\t" + (shown ? "shown" : "hidden") + (death ? "\tdeath" : ""); }

    /** Null for a line that can't be read. */
    static Waypoint fromLine(String line) {
        String[] f = line.split("\t");
        if (f.length < 7) return null;
        try {
            return new Waypoint(f[0], Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), f[4], Integer.parseInt(f[5], 16), !f[6].equals("hidden"), f.length > 7 && f[7].equals("death"));
        } catch (NumberFormatException damaged) { return null; }
    }
}
