package dev.mapleclient.core.render;

/** Finds room for small images in one square texture, left to right in rows. */
public final class ShelfPacker {
    private final int size;
    private int nextX, rowY, rowHeight, x, y;

    public ShelfPacker(int size) { this.size = size; }

    /** Reserves room and points {@link #x()} and {@link #y()} at it, or returns false when the texture is full. */
    public boolean place(int width, int height) {
        if (width > size || height > size) throw new IllegalArgumentException("Image larger than the texture that should hold it");
        if (nextX + width > size) {
            nextX = 0;
            rowY += rowHeight;
            rowHeight = 0;
        }
        if (rowY + height > size) return false;
        x = nextX;
        y = rowY;
        nextX += width;
        rowHeight = Math.max(rowHeight, height);
        return true;
    }

    public int x() { return x; }
    public int y() { return y; }

    public void clear() { nextX = rowY = rowHeight = 0; }
}
