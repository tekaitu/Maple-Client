package dev.mapleclient.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PixelBoundsTest {
    @Test void everyPartOfASpanIsCoveredByItsRoundedBounds() {
        for (int scale = 1; scale <= 6; scale++) {
            for (int from = -13; from <= 13; from++) {
                for (int to = from + 1; to <= from + 40; to++) {
                    int cut = PixelBounds.cut(from, to, scale);
                    String span = from + ".." + to + " cut at " + cut + ", scale " + scale;
                    assertTrue(cut > from && cut <= to, span);
                    assertTrue(covered(from, cut, scale), span);
                    if (cut < to) assertTrue(covered(cut, to, scale), span);
                }
            }
        }
    }

    @Test void spansOnWholeUnitsAreNeverCut() {
        assertEquals(12, PixelBounds.cut(3, 12, 3));
        assertEquals(7, PixelBounds.cut(3, 7, 3));
        assertEquals(6, PixelBounds.cut(2, 7, 3));
    }

    /** Minecraft's rule: position rounded down, size rounded up. */
    private static boolean covered(int from, int to, int scale) {
        int end = (int) Math.floor((double) from / scale) + (int) Math.ceil((double) (to - from) / scale);
        return end * scale >= to;
    }
}
