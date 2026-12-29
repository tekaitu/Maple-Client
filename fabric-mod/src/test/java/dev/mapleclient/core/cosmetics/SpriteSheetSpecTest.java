package dev.mapleclient.core.cosmetics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpriteSheetSpecTest {
    @Test
    void validatesStaticAndHdCapesAndRejectsInvalidFormats() {
        assertDoesNotThrow(() -> SpriteSheetSpec.requireCapeSize(64, 32, null));
        assertDoesNotThrow(() -> SpriteSheetSpec.requireCapeSize(128, 64, null));
        assertDoesNotThrow(() -> SpriteSheetSpec.requireCapeSize(256, 128, null));

        assertThrows(IllegalArgumentException.class, () -> SpriteSheetSpec.requireCapeSize(46, 22, null));
        assertThrows(IllegalArgumentException.class, () -> SpriteSheetSpec.requireCapeSize(64, 64, null));

        assertTrue(SpriteSheetSpec.isGifUrl("https://cdn.mapleclient.net/a.gif?v=1"));
        assertTrue(SpriteSheetSpec.isGifUrl("data:image/gif;base64,R0lGODlh"));
        assertFalse(SpriteSheetSpec.isGifUrl("https://cdn.mapleclient.net/a.png"));
    }

    @Test
    void validatesSpriteSheetsAndComputesDeterministicUvWindows() {
        SpriteSheetSpec vert = SpriteSheetSpec.fromFields(
            "sprite_sheet", "vertical", true, 64, 32, 4, 0, 0, 10, 0, "ping_pong", null, Boolean.TRUE
        );
        assertNotNull(vert);
        assertEquals(1, vert.columns());
        assertEquals(4, vert.rows());
        assertArrayEquals(new int[] { 0, 1, 2, 3, 2, 1 }, vert.sequence());
        assertDoesNotThrow(() -> SpriteSheetSpec.requireCapeSize(64, 128, vert));
        assertThrows(IllegalArgumentException.class, () -> SpriteSheetSpec.requireCapeSize(64, 96, vert));

        assertArrayEquals(new float[] { 0f, 0f, 1f, 0.25f }, vert.uvWindowAt(0), 1e-6f);
        assertArrayEquals(new float[] { 0f, 0.75f, 1f, 0.25f }, vert.uvWindowAt(300), 1e-6f);
        assertArrayEquals(new float[] { 0f, 0.50f, 1f, 0.25f }, vert.uvWindowAt(400), 1e-6f);

        SpriteSheetSpec horiz = SpriteSheetSpec.fromFields(
            "sprite_sheet", "horizontal", true, 64, 32, 4, 0, 0, 8, 0, "reverse", null, Boolean.TRUE
        );
        assertNotNull(horiz);
        assertEquals(4, horiz.columns());
        assertEquals(1, horiz.rows());
        assertArrayEquals(new int[] { 3, 2, 1, 0 }, horiz.sequence());
        assertDoesNotThrow(() -> SpriteSheetSpec.requireCapeSize(256, 32, horiz));

        SpriteSheetSpec once = SpriteSheetSpec.fromFields(
            "sprite_sheet", "vertical", true, 64, 32, 4, 0, 0, 10, 0, "forward", null, Boolean.FALSE
        );
        assertNotNull(once);
        assertEquals(3, once.frameIndexAt(9999));

        SpriteSheetSpec grid = SpriteSheetSpec.fromFields(
            "sprite_sheet", "grid", true, 64, 32, 3, 2, 2, 10, 0, "forward", new int[] { 0, 2, 1, 2 }, Boolean.TRUE
        );
        assertNotNull(grid);
        assertDoesNotThrow(() -> SpriteSheetSpec.requireCapeSize(128, 64, grid));
        assertArrayEquals(new int[] { 0, 2, 1, 2 }, grid.sequence());
    }
}
