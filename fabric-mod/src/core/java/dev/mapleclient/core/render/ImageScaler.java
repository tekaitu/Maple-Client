package dev.mapleclient.core.render;

/** Resizes an image by averaging the area each new pixel covers, which keeps thin strokes even at every size. */
public final class ImageScaler {
    private ImageScaler() { }

    /** ARGB pixels, not premultiplied, row by row. */
    public static int[] resize(int[] argb, int width, int height, int toWidth, int toHeight) {
        // Rows first, then columns: far fewer additions than visiting the whole area of each new pixel.
        float[] rows = new float[toWidth * height * 4];
        double stepX = width / (double) toWidth, stepY = height / (double) toHeight;
        for (int x = 0; x < toWidth; x++) {
            for (int sx = (int) (x * stepX), end = end((x + 1) * stepX, width); sx < end; sx++) {
                float part = (float) (Math.min(sx + 1, (x + 1) * stepX) - Math.max(sx, x * stepX));
                for (int y = 0; y < height; y++) {
                    int pixel = argb[y * width + sx], alpha = pixel >>> 24;
                    if (alpha == 0) continue;
                    float weight = alpha * part;
                    int at = (y * toWidth + x) * 4;
                    rows[at] += weight;
                    rows[at + 1] += (pixel >> 16 & 0xFF) * weight;
                    rows[at + 2] += (pixel >> 8 & 0xFF) * weight;
                    rows[at + 3] += (pixel & 0xFF) * weight;
                }
            }
        }
        int[] out = new int[toWidth * toHeight];
        float[] sums = new float[toWidth * 4];
        double area = stepX * stepY;
        for (int y = 0; y < toHeight; y++) {
            java.util.Arrays.fill(sums, 0);
            for (int sy = (int) (y * stepY), end = end((y + 1) * stepY, height); sy < end; sy++) {
                float part = (float) (Math.min(sy + 1, (y + 1) * stepY) - Math.max(sy, y * stepY));
                for (int i = 0, from = sy * toWidth * 4; i < sums.length; i++) sums[i] += rows[from + i] * part;
            }
            for (int x = 0; x < toWidth; x++) {
                float alpha = sums[x * 4];
                if (alpha > 0) out[y * toWidth + x] = (int) Math.min(255, Math.round(alpha / area)) << 24
                    | Math.round(sums[x * 4 + 1] / alpha) << 16 | Math.round(sums[x * 4 + 2] / alpha) << 8 | Math.round(sums[x * 4 + 3] / alpha);
            }
        }
        return out;
    }

    private static int end(double edge, int length) { return Math.min(length, (int) Math.ceil(edge)); }
}
