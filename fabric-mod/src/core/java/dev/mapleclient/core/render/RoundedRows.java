package dev.mapleclient.core.render;

/** Cuts a rounded rectangle into rows of equal width, for pictures that can only be drawn as rectangles. */
public final class RoundedRows {
    private RoundedRows() { }

    public interface Row {
        /** The rows from {@code start} up to {@code end}, each shorter by {@code inset} at both ends. All in whole pixels. */
        void draw(int inset, int start, int end);
    }

    /** Calls {@code row} from top to bottom. No row reaches outside the rounded shape. */
    public static void of(int width, int height, float radius, Row row) {
        float corner = Math.max(0f, Math.min(radius, Math.min(width, height) / 2f));
        int start = 0, inset = inset(0, height, corner);
        for (int y = 1; y <= height; y++) {
            int next = y == height ? -1 : inset(y, height, corner);
            if (next == inset) continue;
            if (width > 2 * inset) row.draw(inset, start, y);
            start = y;
            inset = next;
        }
    }

    private static int inset(int y, int height, float corner) {
        // The edge of the row that is farther from the middle.
        float outside = corner - Math.min(y, height - 1 - y);
        return outside <= 0 ? 0 : (int) Math.ceil(corner - Math.sqrt(Math.max(0f, corner * corner - outside * outside)));
    }
}
