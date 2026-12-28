package dev.mapleclient.core.render;

/** Resizes an image by averaging the area each new pixel covers, which keeps thin strokes even at every size. */
public final class ImageScaler {
    private ImageScaler() { }

    /** ARGB pixels, not premultiplied, row by row. */
    public static int[] resize(int[] argb, int width, int height, int toWidth, int toHeight) {
        int[] out = new int[toWidth * toHeight];
        double stepX = width / (double) toWidth, stepY = height / (double) toHeight;
        for (int y = 0; y < toHeight; y++) {
            for (int x = 0; x < toWidth; x++) {
                double alpha = 0, red = 0, green = 0, blue = 0;
                for (int sy = (int) (y * stepY); sy < Math.min(height, (y + 1) * stepY); sy++) {
                    double wy = Math.min(sy + 1, (y + 1) * stepY) - Math.max(sy, y * stepY);
                    for (int sx = (int) (x * stepX); sx < Math.min(width, (x + 1) * stepX); sx++) {
                        int pixel = argb[sy * width + sx];
                        double weight = (pixel >>> 24) * wy * (Math.min(sx + 1, (x + 1) * stepX) - Math.max(sx, x * stepX));
                        alpha += weight;
                        red += (pixel >> 16 & 0xFF) * weight;
                        green += (pixel >> 8 & 0xFF) * weight;
                        blue += (pixel & 0xFF) * weight;
                    }
                }
                if (alpha > 0) out[y * toWidth + x] = (int) Math.min(255, Math.round(alpha / (stepX * stepY))) << 24
                    | (int) Math.round(red / alpha) << 16 | (int) Math.round(green / alpha) << 8 | (int) Math.round(blue / alpha);
            }
        }
        return out;
    }
}
