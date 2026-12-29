package dev.mapleclient.core.cosmetics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A cosmetic as Maple-UI has prepared it from its files: corners that only have to be moved with the player and drawn. Every number means
 * what the crate {@code maple-ui-cosmetics} says; this class has no opinion about models.
 */
public final class CosmeticModel {
    /** Numbers per corner: x, y, z in blocks from where the bone turns, u, v and the direction the side faces. A side has 4 corners. */
    public static final int STRIDE = 8;
    private static final int PICTURE = 3, PART = 3, HINGE = 3;

    /** The part of the player that something is fixed to, in Maple-UI's order. */
    public enum Bone { HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG }

    /** How a part moves by itself, in Maple-UI's order. */
    public enum Motion { STILL, CAPE, PET, RIGHT_WING, LEFT_WING }

    /** Sides that move together, around their hinge. */
    public static final class Part {
        public final Bone bone;
        public final Motion motion;
        public final float hingeX, hingeY, hingeZ;
        private final float[] corners;

        Part(Bone bone, Motion motion, float hingeX, float hingeY, float hingeZ, float[] corners) {
            this.bone = bone;
            this.motion = motion;
            this.hingeX = hingeX;
            this.hingeY = hingeY;
            this.hingeZ = hingeZ;
            this.corners = corners;
        }

        /** {@link #STRIDE} numbers for each corner. Not a copy. */
        public float[] corners() { return corners; }
    }

    private final int width, height;
    private final boolean seeThrough;
    private final List<Part> parts;

    private CosmeticModel(int width, int height, boolean seeThrough, List<Part> parts) {
        this.width = width;
        this.height = height;
        this.seeThrough = seeThrough;
        this.parts = Collections.unmodifiableList(parts);
    }

    /**
     * @param layout  width and height of the picture and 1 when it is see-through, then bone, motion and number of corners of each part
     * @param numbers the hinge of each part, followed by its corners
     */
    public static CosmeticModel of(int[] layout, float[] numbers) {
        List<Part> parts = new ArrayList<Part>();
        int at = 0;
        for (int i = PICTURE; i < layout.length; i += PART) {
            int end = at + HINGE + layout[i + 2] * STRIDE;
            parts.add(new Part(Bone.values()[layout[i]], Motion.values()[layout[i + 1]], numbers[at], numbers[at + 1], numbers[at + 2],
                Arrays.copyOfRange(numbers, at + HINGE, end)));
            at = end;
        }
        if (at != numbers.length) throw new IllegalArgumentException("The layout does not fit the corners");
        return new CosmeticModel(layout[0], layout[1], layout[2] != 0, parts);
    }

    /** The size of the picture in pixels. */
    public int width() { return width; }
    public int height() { return height; }

    /** Whether something behind the picture can shine through, which takes the game longer to draw. */
    public boolean seeThrough() { return seeThrough; }

    public List<Part> parts() { return parts; }

    public boolean has(Motion motion) {
        for (int i = 0; i < parts.size(); i++) if (parts.get(i).motion == motion) return true;
        return false;
    }
}
