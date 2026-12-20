package dev.mapleclient.core.cosmetics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpriteSheetSpecTest {
    private static byte[] makePng(int width, int height, boolean includeApngChunk) {
        int extraLen = includeApngChunk ? 20 : 0;
        byte[] out = new byte[8 + 25 + extraLen + 12];
        byte[] sig = new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };
        System.arraycopy(sig, 0, out, 0, 8);
        // IHDR length = 13
        writeIntBe(out, 8, 13);
        out[12] = 'I'; out[13] = 'H'; out[14] = 'D'; out[15] = 'R';
        writeIntBe(out, 16, width);
        writeIntBe(out, 20, height);
        out[24] = 8; // bit depth
        out[25] = 6; // RGBA color type
        int off = 33;
        if (includeApngChunk) {
            writeIntBe(out, off, 8);
            out[off + 4] = 'a'; out[off + 5] = 'c'; out[off + 6] = 'T'; out[off + 7] = 'L';
            writeIntBe(out, off + 8, 2);
            off += 20;
        }
        writeIntBe(out, off, 0);
        out[off + 4] = 'I'; out[off + 5] = 'E'; out[off + 6] = 'N'; out[off + 7] = 'D';
        return out;
    }

    private static void writeIntBe(byte[] out, int off, int value) {
        out[off] = (byte) ((value >>> 24) & 0xFF);
        out[off + 1] = (byte) ((value >>> 16) & 0xFF);
        out[off + 2] = (byte) ((value >>> 8) & 0xFF);
        out[off + 3] = (byte) (value & 0xFF);
    }

    @Test
    void validatesStaticAndHdCapesAndRejectsInvalidFormats() {
        assertDoesNotThrow(() -> SpriteSheetSpec.validateCapePng(makePng(64, 32, false), null));
        assertDoesNotThrow(() -> SpriteSheetSpec.validateCapePng(makePng(128, 64, false), null));
        assertDoesNotThrow(() -> SpriteSheetSpec.validateCapePng(makePng(256, 128, false), null));

        assertThrows(IllegalArgumentException.class, () -> SpriteSheetSpec.validateCapePng(makePng(46, 22, false), null));
        assertThrows(IllegalArgumentException.class, () -> SpriteSheetSpec.validateCapePng(makePng(64, 64, false), null));
        assertThrows(IllegalArgumentException.class, () -> SpriteSheetSpec.validateCapePng(makePng(64, 32, true), null));
        assertThrows(IllegalArgumentException.class, () -> SpriteSheetSpec.validateCapePng("GIF89a......".getBytes(), null));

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
        assertDoesNotThrow(() -> SpriteSheetSpec.validateCapePng(makePng(64, 128, false), vert));
        assertThrows(IllegalArgumentException.class, () -> SpriteSheetSpec.validateCapePng(makePng(64, 96, false), vert));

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
        assertDoesNotThrow(() -> SpriteSheetSpec.validateCapePng(makePng(256, 32, false), horiz));

        SpriteSheetSpec once = SpriteSheetSpec.fromFields(
            "sprite_sheet", "vertical", true, 64, 32, 4, 0, 0, 10, 0, "forward", null, Boolean.FALSE
        );
        assertNotNull(once);
        assertEquals(3, once.frameIndexAt(9999));

        SpriteSheetSpec grid = SpriteSheetSpec.fromFields(
            "sprite_sheet", "grid", true, 64, 32, 3, 2, 2, 10, 0, "forward", new int[] { 0, 2, 1, 2 }, Boolean.TRUE
        );
        assertNotNull(grid);
        assertDoesNotThrow(() -> SpriteSheetSpec.validateCapePng(makePng(128, 64, false), grid));
        assertArrayEquals(new int[] { 0, 2, 1, 2 }, grid.sequence());
    }

    @Test
    void standaloneCapeMeshUsesStandardSixFaceCapeUvLayout() {
        BbModel cape = BbModel.createStandaloneCape("Aurora Cape");
        assertEquals(1, cape.totalCubes());
        assertEquals(1, cape.rootGroups().size());
        BbModel.Group group = cape.rootGroups().get(0);
        assertEquals(BbModel.BoneAnchor.CAPE, group.anchor());
        assertEquals(6, group.cubes().get(0).quads().size());
    }
}
