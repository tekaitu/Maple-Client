package dev.mapleclient.core.visual;

import dev.mapleclient.core.runtime.Background;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * The outer layer of a player skin as solid shapes: every painted pixel stands out from the body, and unpainted ones leave a gap with
 * real edges. Corners are in blocks around the point the body part turns around, as the game's own model has them.
 */
public final class SkinShape {
    /** The skin's width and height in pixels. */
    public static final int SIZE = 64;
    /** Numbers per corner: x, y, z, u, v and the direction the side faces. A side has 4 corners. */
    public static final int STRIDE = 8;
    /** The game does not draw pixels that are fainter than this. */
    private static final int VISIBLE = 26;
    /** The game's helmet starts here, so nothing may stand out further. */
    private static final float LIMIT = 0.95f;

    /** The pieces of the outer layer, with where they are on the skin, their first corner and their size in pixels. */
    public enum Part {
        // The last number keeps pieces that overlap from lying in exactly the same plane, which flickers.
        HAT(32, 0, -4, -8, -4, 8, 8, 8, 0.25f),
        JACKET(16, 32, -4, 0, -2, 8, 12, 4, 0),
        RIGHT_SLEEVE(40, 32, -3, -2, -2, 4, 12, 4, -0.03f),
        LEFT_SLEEVE(48, 48, -1, -2, -2, 4, 12, 4, -0.03f),
        RIGHT_PANTS(0, 32, -2, 0, -2, 4, 12, 4, -0.06f),
        LEFT_PANTS(0, 48, -2, 0, -2, 4, 12, 4, -0.09f);

        private final int u, v, x, y, z, width, height, length;
        private final float extra;

        Part(int u, int v, int x, int y, int z, int width, int height, int length, float extra) {
            this.u = u;
            this.v = v;
            this.x = x;
            this.y = y;
            this.z = z;
            this.width = width;
            this.height = height;
            this.length = length;
            this.extra = extra;
        }
    }

    // The sides of a box: towards -x, +x, -y, +y, -z and +z. Dividing by 2 gives the axis.
    private static final int LEFT = 0, RIGHT = 1, TOP = 2, BOTTOM = 3, FRONT = 4, BACK = 5;

    private final float[][] parts = new float[Part.values().length][];

    /**
     * @param pixels the skin's {@link #SIZE} × {@link #SIZE} colours with their opacity in the highest byte
     * @param slim   whether the arms are 3 pixels wide
     * @param depth  how far the pixels stand out, in pixels
     */
    public SkinShape(int[] pixels, boolean slim, float depth) {
        if (pixels.length != SIZE * SIZE) throw new IllegalArgumentException("not a 64 × 64 skin");
        for (Part part : Part.values()) parts[part.ordinal()] = new Builder(pixels, part, slim, Math.min(LIMIT, depth + part.extra)).build();
    }

    /**
     * Builds a shape beside the game. The game shows the flat layer until it is ready.
     *
     * @param pixels reads the skin, also beside the game, or gives null when it has no usable picture
     * @return the shape, or null without a usable picture
     */
    public static CompletableFuture<SkinShape> later(Supplier<int[]> pixels, boolean slim, float depth) {
        return CompletableFuture.supplyAsync(() -> {
            int[] skin = pixels.get();
            return skin == null ? null : new SkinShape(skin, slim, depth);
        }, Background.THREADS).exceptionally(unusable -> null);
    }

    /** The corners of a piece, {@link #STRIDE} numbers each. Empty when nothing is painted. Not a copy. */
    public float[] corners(Part part) { return parts[part.ordinal()]; }

    /** How many four-cornered sides all pieces have together. */
    public int sides() {
        int numbers = 0;
        for (float[] part : parts) numbers += part.length;
        return numbers / (4 * STRIDE);
    }

    private static final class Builder {
        final int[] pixels, size, origin, step = new int[3];
        final int u, v;
        final float depth;
        /** Where the corners of the next side are in space, and then on the skin. */
        final float[][] corner = new float[4][5];
        float[] out = new float[STRIDE * 4 * 64];
        int length;

        Builder(int[] pixels, Part part, boolean slim, float depth) {
            boolean thin = slim && (part == Part.RIGHT_SLEEVE || part == Part.LEFT_SLEEVE);
            this.pixels = pixels;
            this.depth = depth;
            u = part.u;
            v = part.v;
            size = new int[] {thin ? 3 : part.width, part.height, part.length};
            origin = new int[] {thin && part == Part.RIGHT_SLEEVE ? part.x + 1 : part.x, part.y, part.z};
        }

        float[] build() {
            for (int side = LEFT; side <= BACK; side++) {
                int columns = columns(side), rows = rows(side);
                boolean[] painted = new boolean[columns * rows];
                for (int j = 0; j < rows; j++) for (int i = 0; i < columns; i++) painted[j * columns + i] = painted(side, i, j);
                for (int i = 0; i < columns; i++) {
                    edges(side, i, 0, -1, 0, rows);
                    edges(side, i, 0, 1, 0, rows);
                }
                for (int j = 0; j < rows; j++) {
                    edges(side, 0, j, 0, -1, columns);
                    edges(side, 0, j, 0, 1, columns);
                }
                surface(side, painted, columns, rows);
            }
            return Arrays.copyOf(out, length);
        }

        int columns(int side) { return side <= RIGHT ? size[2] : size[0]; }
        int rows(int side) { return side == TOP || side == BOTTOM ? size[2] : size[1]; }

        /** Where a side starts on the skin. */
        int left(int side) {
            int w = size[0], d = size[2];
            return u + (side == LEFT ? 0 : side == RIGHT || side == BOTTOM ? d + w : side == BACK ? 2 * d + w : d);
        }
        int top(int side) { return side == TOP || side == BOTTOM ? v : v + size[2]; }

        boolean painted(int side, int i, int j) { return pixels[(top(side) + j) * SIZE + left(side) + i] >>> 24 >= VISIBLE; }

        /** Whether the pixel next to this one is painted, also around the corner of the box. */
        boolean paintedBeside(int side, int i, int j, int di, int dj) {
            if (i + di >= 0 && i + di < columns(side) && j + dj >= 0 && j + dj < rows(side)) return painted(side, i + di, j + dj);
            float[] here = corner[0], there = corner[1];
            point(side, i + 0.5f, j + 0.5f, here);
            point(side, i + di + 0.5f, j + dj + 0.5f, there);
            int next = 0;
            for (int axis = 0; axis < 3; axis++) if (Math.abs(there[axis] - here[axis]) > 0.5f) next = axis * 2 + (there[axis] > here[axis] ? 1 : 0);
            // The cube of the box both pixels belong to.
            for (int axis = 0; axis < 3; axis++) step[axis] = Math.min(size[axis] - 1, (int) here[axis]);
            int x = step[0], y = step[1], z = step[2], w = size[0], d = size[2];
            switch (next) {
                case LEFT: return painted(next, d - 1 - z, y);
                case RIGHT: return painted(next, z, y);
                case FRONT: return painted(next, x, y);
                case BACK: return painted(next, w - 1 - x, y);
                default: return painted(next, x, d - 1 - z);
            }
        }

        /** A place on a side of the box, counted in the skin's pixels from the side's upper left. */
        void point(int side, float i, float j, float[] p) {
            int w = size[0], h = size[1], d = size[2];
            switch (side) {
                case LEFT: set(p, 0, j, d - i); break;
                case RIGHT: set(p, w, j, i); break;
                case TOP: set(p, i, 0, d - j); break;
                case BOTTOM: set(p, i, h, d - j); break;
                case FRONT: set(p, i, j, 0); break;
                default: set(p, w - i, j, d); break;
            }
        }

        static void set(float[] p, float x, float y, float z) {
            p[0] = x;
            p[1] = y;
            p[2] = z;
        }

        /** Moves a place on the box out to the surface. All sides together stay closed, because the whole box grows around its middle. */
        void raise(float[] p) {
            for (int axis = 0; axis < 3; axis++) p[axis] = size[axis] / 2f + (p[axis] - size[axis] / 2f) * (1 + 2 * depth / size[axis]);
        }

        /** The painted pixels as few, large rectangles. */
        void surface(int side, boolean[] painted, int columns, int rows) {
            for (int j = 0; j < rows; j++) for (int i = 0; i < columns; i++) {
                if (!painted[j * columns + i]) continue;
                int right = i + 1, bottom = j + 1;
                while (right < columns && painted[j * columns + right]) right++;
                grow:
                for (; bottom < rows; bottom++) for (int k = i; k < right; k++) if (!painted[bottom * columns + k]) break grow;
                for (int k = j; k < bottom; k++) Arrays.fill(painted, k * columns + i, k * columns + right, false);
                place(0, side, right, j, right, j);
                place(1, side, i, j, i, j);
                place(2, side, i, bottom, i, bottom);
                place(3, side, right, bottom, right, bottom);
                for (float[] p : corner) raise(p);
                add(side);
            }
        }

        /** The edges of a row or column of pixels towards one direction, from the body out to the surface, where the pixel beside is not painted. */
        void edges(int side, int i, int j, int di, int dj, int count) {
            int along = di == 0 ? 1 : 0, down = 1 - along;
            for (int start = 0; start < count; start++) {
                int end = start;
                while (end < count && edge(side, i + along * end, j + down * end, di, dj)) end++;
                if (end == start) continue;
                // Around the pixels the way a clock turns: down on the right, up on the left.
                boolean forward = di > 0 || dj < 0;
                int a = forward ? start : end, b = forward ? end : start;
                float line = (di == 0 ? j : i) + (di + dj > 0 ? 1 : 0), colour = (di == 0 ? j : i) + 0.5f;
                for (int k = 0; k < 4; k++) {
                    int at = k == 0 || k == 3 ? a : b;
                    if (di == 0) place(k, side, at, line, at, colour);
                    else place(k, side, line, at, colour, at);
                }
                raise(corner[0]);
                raise(corner[1]);
                add(side);
                start = end;
            }
        }

        boolean edge(int side, int i, int j, int di, int dj) { return painted(side, i, j) && !paintedBeside(side, i, j, di, dj); }

        void place(int k, int side, float i, float j, float skinI, float skinJ) {
            point(side, i, j, corner[k]);
            corner[k][3] = (left(side) + skinI) / SIZE;
            corner[k][4] = (top(side) + skinJ) / SIZE;
        }

        /** Adds the side between the four corners. */
        void add(int side) {
            if (length + 4 * STRIDE > out.length) out = Arrays.copyOf(out, out.length * 2);
            // The skin shows the bottom mirrored, so its corners go around the other way.
            int turn = side == BOTTOM ? 1 : 0;
            float[] a = corner[turn], b = corner[1 - turn], c = corner[2 + turn];
            float ax = b[0] - a[0], ay = b[1] - a[1], az = b[2] - a[2], bx = c[0] - b[0], by = c[1] - b[1], bz = c[2] - b[2];
            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, size = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            for (int k = 0; k < 4; k++) {
                float[] p = corner[k ^ turn];
                for (int axis = 0; axis < 3; axis++) out[length++] = (p[axis] + origin[axis]) / 16;
                out[length++] = p[3];
                out[length++] = p[4];
                out[length++] = nx / size;
                out[length++] = ny / size;
                out[length++] = nz / size;
            }
        }
    }
}
