package dev.mapleclient.core.asset;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AssetDensityTest {
    @Test void choosesSmallestVariantThatCoversPhysicalDensity() {
        assertEquals(1, AssetDensity.choose(1d, 1, 2, 4));
        assertEquals(2, AssetDensity.choose(1.5d, 1, 2, 4));
        assertEquals(2, AssetDensity.choose(2d, 1, 2, 4));
        assertEquals(4, AssetDensity.choose(3d, 1, 2, 4));
        assertEquals(4, AssetDensity.choose(5d, 1, 2, 4));
    }

    @Test void fallsBackSafelyForInvalidRatiosAndRejectsInvalidVariants() {
        assertEquals(1, AssetDensity.choose(Double.NaN, 1, 2, 4));
        assertEquals(1, AssetDensity.choose(Double.NEGATIVE_INFINITY, 1, 2, 4));
        assertThrows(IllegalArgumentException.class, () -> AssetDensity.choose(1, new int[0]));
        assertThrows(IllegalArgumentException.class, () -> AssetDensity.choose(1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> AssetDensity.choose(1, 0, 2));
    }

    @Test void computesRatioFromFramebufferAndLogicalDimensions() {
        assertEquals(2d, AssetDensity.pixelRatio(1280, 720, 640, 360));
        assertEquals(1d, AssetDensity.pixelRatio(0, 720, 640, 360));
        assertEquals(1d, AssetDensity.pixelRatio(1280, 720, 0, 360));
    }
}
