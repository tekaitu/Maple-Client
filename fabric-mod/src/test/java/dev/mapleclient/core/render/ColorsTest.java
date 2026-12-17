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
}
