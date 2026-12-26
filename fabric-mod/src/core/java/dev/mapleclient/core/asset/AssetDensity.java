package dev.mapleclient.core.asset;

import java.util.Arrays;

/** Host-independent helpers for choosing raster artwork from its physical pixel density. */
public final class AssetDensity {
    private AssetDensity() { }

    /**
     * Returns the smallest available scale that can cover the requested framebuffer density.
     * When a host needs more density than the largest source, the largest source is returned and
     * the caller may scale it by the remaining fractional amount.
     */
    public static int choose(double pixelRatio, int... availableScales) {
        if (availableScales == null || availableScales.length == 0) {
            throw new IllegalArgumentException("At least one asset scale is required");
        }
        int[] scales = availableScales.clone();
        Arrays.sort(scales);
        for (int i = 0; i < scales.length; i++) {
            if (scales[i] < 1 || (i > 0 && scales[i] == scales[i - 1])) {
                throw new IllegalArgumentException("Asset scales must be unique positive integers");
            }
        }
        double requested = Double.isFinite(pixelRatio) ? Math.max(1d, pixelRatio) : 1d;
        for (int scale : scales) if (scale >= requested) return scale;
        return scales[scales.length - 1];
    }

    /**
     * Computes the host's physical-to-logical pixel ratio without depending on a windowing API.
     * Width and height can differ by a fraction because hosts round scaled dimensions.
     */
    public static double pixelRatio(int framebufferWidth, int framebufferHeight, int logicalWidth, int logicalHeight) {
        if (framebufferWidth <= 0 || framebufferHeight <= 0 || logicalWidth <= 0 || logicalHeight <= 0) return 1d;
        double horizontal = framebufferWidth / (double) logicalWidth;
        double vertical = framebufferHeight / (double) logicalHeight;
        return Math.max(1d, Math.max(horizontal, vertical));
    }
}
