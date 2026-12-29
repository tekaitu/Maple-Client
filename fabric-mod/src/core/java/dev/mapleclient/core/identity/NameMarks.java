package dev.mapleclient.core.identity;

/**
 * The marks beside names, drawn by {@code tools/IconSheet.java} into one sheet per height ({@code textures/font/marks_<height>.png}):
 * the same Maple leaf for everybody, in the colour of the rank.
 *
 * <p>Minecraft draws text without smoothing. A mark is therefore only as clean as its picture is close to the size on the screen, so the
 * picture is chosen by that size.
 */
public final class NameMarks {
    private static final int[] HEIGHTS = {9, 12, 15, 18, 22, 27, 36, 45, 64};
    /** Marks on one sheet: the ranks in the order of {@link MapleRank}. */
    public static final int COUNT = MapleRank.values().length;
    /** Height of a mark in GUI units, the height of the box behind a nametag. */
    public static final int UNITS = 9;

    private NameMarks() { }

    public static int sizes() { return HEIGHTS.length; }
    public static int height(int size) { return HEIGHTS[size]; }

    /** The sheet for a mark that is {@code pixels} high on the screen: the smallest that needs no more than a little enlarging. */
    public static int size(float pixels) {
        for (int i = 0; i < HEIGHTS.length; i++) if (HEIGHTS[i] * 1.1f >= pixels) return i;
        return HEIGHTS.length - 1;
    }
}
