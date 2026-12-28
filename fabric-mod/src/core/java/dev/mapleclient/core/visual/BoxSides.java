package dev.mapleclient.core.visual;

/** The six sides of a box as quads that face outward, so the game leaves out the sides on the far side of the block. */
public final class BoxSides {
    /** Takes one corner at a time, four for each side. */
    public interface Corners { void add(double x, double y, double z); }

    // One digit per corner: 1 for the far end on x, 2 on y, 4 on z.
    private static final String CORNERS = "0154" + "2673" + "0231" + "4576" + "0462" + "1375";

    private BoxSides() { }

    public static void add(double x0, double y0, double z0, double x1, double y1, double z1, Corners out) {
        for (int i = 0; i < CORNERS.length(); i++) {
            int corner = CORNERS.charAt(i) - '0';
            out.add((corner & 1) == 0 ? x0 : x1, (corner & 2) == 0 ? y0 : y1, (corner & 4) == 0 ? z0 : z1);
        }
    }
}
