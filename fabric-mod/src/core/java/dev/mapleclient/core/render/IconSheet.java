package dev.mapleclient.core.render;

/** The decoded sheet of {@link Icons}. Only its coverage is kept, because every icon is white and gets its color when drawn. */
public final class IconSheet {
    /** Below {@code assets/maple_core/}. */
    public static final String PATH = "textures/gui/icons.png";
    private final byte[] alpha;
    private final int cell;

    public IconSheet(int[] argb, int width, int height) {
        cell = width / Icons.COLUMNS;
        if (cell < 1 || width != cell * Icons.COLUMNS || height != cell * Icons.ROWS) {
            throw new IllegalArgumentException("Maple icon sheet is " + width + " x " + height + ", not "
                + Icons.COLUMNS + " by " + Icons.ROWS + " square cells");
        }
        alpha = new byte[argb.length];
        for (int i = 0; i < argb.length; i++) alpha[i] = (byte) (argb[i] >>> 24);
    }

    /** One icon as white ARGB pixels at exactly the size it is shown at. An unknown number gives an empty image. */
    public int[] image(int icon, int pixels) {
        if (icon < 0 || icon >= Icons.COUNT) return new int[pixels * pixels];
        int[] source = new int[cell * cell];
        int start = icon / Icons.COLUMNS * cell * cell * Icons.COLUMNS + icon % Icons.COLUMNS * cell;
        for (int y = 0; y < cell; y++) {
            for (int x = 0; x < cell; x++) source[y * cell + x] = alpha[start + y * cell * Icons.COLUMNS + x] << 24 | 0xFFFFFF;
        }
        return ImageScaler.resize(source, cell, cell, pixels, pixels);
    }
}
