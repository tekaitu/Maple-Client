package dev.mapleclient.client.compat;

/** A part of the interface; the game has a class like this since 1.19.4. */
public record ScreenRectangle(int left, int top, int width, int height) {
    private static final ScreenRectangle EMPTY = new ScreenRectangle(0, 0, 0, 0);

    public static ScreenRectangle empty() { return EMPTY; }
    public int right() { return left + width; }
    public int bottom() { return top + height; }

    /** @return null when they don't meet */
    public ScreenRectangle intersection(ScreenRectangle other) {
        int x = Math.max(left, other.left), y = Math.max(top, other.top), r = Math.min(right(), other.right()), b = Math.min(bottom(), other.bottom());
        return x < r && y < b ? new ScreenRectangle(x, y, r - x, b - y) : null;
    }
}
