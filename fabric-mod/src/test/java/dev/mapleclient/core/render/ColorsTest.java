package dev.mapleclient.core.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ColorsTest {
    @Test void alphaHelpers() {
        assertEquals(0x80, Colors.alpha(0x80112233));
        assertEquals(0xFF112233, Colors.withAlpha(0x00112233, 255));
        assertEquals(0x00112233, Colors.withAlpha(0xFF112233, -5));
        assertEquals(0xFF112233, Colors.withAlpha(0x00112233, 999));
        assertEquals(0x40112233, Colors.scaleAlpha(0x80112233, 0.5f));
    }

    @Test void textOnTopOfAColourStaysReadable() {
        assertEquals(0xFF14161A, Colors.onColor(0xFFE25303), "dark ink gives stronger contrast on the Maple orange");
        assertEquals(0xFF14161A, Colors.onColor(0xFFFFD000), "dark ink on a light yellow accent");
        assertEquals(0xFFFFFFFF, Colors.onColor(0xFF000000));
        assertEquals(0xFF14161A, Colors.onColor(0xFFFFFFFF));
        assertTrue(Colors.luminance(0xFFFFFFFF) > 0.99f && Colors.luminance(0xFF000000) < 0.01f);
    }

    @Test void mixEndpointsAndMidpoint() {
        assertEquals(0xFF000000, Colors.mix(0xFF000000, 0xFFFFFFFF, 0f));
        assertEquals(0xFFFFFFFF, Colors.mix(0xFF000000, 0xFFFFFFFF, 1f));
        assertEquals(0xFF808080, Colors.mix(0xFF000000, 0xFFFFFFFF, 0.5f));
        assertEquals(0xFFFFFFFF, Colors.mix(0xFF000000, 0xFFFFFFFF, 7f), "t is clamped");
    }

    @Test void coloursBecomeReadableOnLightAndDarkPanels() {
        int cream = 0xFFFFF4EB, dark = 0xFF101013;
        for (int color : new int[] {0xFFFFFFFF, 0xFFFFFF55, 0xFF55FFFF, 0xFF55FF55, 0xFFFF55FF, 0xFFFFAA00, 0xFF0000AA, 0xFF000000, 0xFF808080})
            for (int panel : new int[] {cream, dark})
                assertTrue(Colors.contrast(Colors.readable(color, panel), panel) >= 4.5, Integer.toHexString(color));
        assertEquals(0xFF0000AA, Colors.readable(0xFF0000AA, cream), "what can be read stays as it is");
        assertEquals(0x80, Colors.alpha(Colors.readable(0x80FFFFFF, cream)));
    }
}
