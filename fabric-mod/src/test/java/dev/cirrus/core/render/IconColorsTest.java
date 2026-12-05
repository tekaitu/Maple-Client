package dev.cirrus.core.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IconColorsTest {
    @Test void everyGlyphCellHasAColourPair() {
        assertEquals(Icons.COLUMNS * Icons.ROWS, IconColors.COUNT, "the colour table matches the glyph sheet");
    }

    @Test void topIsLighterThanBottomForTheColourfulIcons() {
        for (int i = 0; i < IconColors.COUNT; i++) {
            assertTrue(Colors.luminance(IconColors.top(i)) >= Colors.luminance(IconColors.bottom(i)) - 0.001f, "icon " + i + " fades from light to deep");
            assertEquals(0xFF, Colors.alpha(IconColors.base(i)));
        }
    }

    @Test void indexWraps() {
        assertEquals(IconColors.top(0), IconColors.top(IconColors.COUNT));
    }
}
