package dev.mapleclient.client.asset;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.InputStream;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlyphAtlasTest {
    private static final int GRID = 8;
    private static final int BASE_CELL = 64;

    @Test
    void allDensityAtlasesKeepTheEightByEightGlyphLayoutAndGeometry() throws Exception {
        BufferedImage base = read("glyphs.png");
        assertAtlasDimensions(base, 1);

        for (int density : new int[] {2, 4}) {
            BufferedImage scaled = read("glyphs-" + density + "x.png");
            assertAtlasDimensions(scaled, density);
            for (int index = 0; index < GRID * GRID; index++) {
                Bounds expected = bounds(base, index, BASE_CELL);
                Bounds actual = bounds(scaled, index, BASE_CELL * density);
                assertTrue(expected.present(), "base atlas glyph " + index + " is empty");
                assertTrue(actual.present(), density + "x atlas glyph " + index + " is empty");
                assertNear(expected.left(), actual.left(), density, "left bound of glyph " + index);
                assertNear(expected.top(), actual.top(), density, "top bound of glyph " + index);
                assertNear(expected.right(), actual.right(), density, "right bound of glyph " + index);
                assertNear(expected.bottom(), actual.bottom(), density, "bottom bound of glyph " + index);
            }
        }
        for (int index = 0; index < GRID * GRID; index++) {
            assertTrue(bounds(base, index, BASE_CELL).present(), "base atlas glyph " + index + " is empty");
        }
        assertTrue(components(base, 0, BASE_CELL) >= 2, "singleplayer glyph lost its body primitive");
        assertTrue(components(base, 1, BASE_CELL) >= 3, "multiplayer glyph lost both of its people primitives");
        assertTrue(components(base, 7, BASE_CELL) >= 4, "chat glyph lost its message dots");
        assertTrue(components(base, 6, BASE_CELL) >= 4, "grid glyph lost one of its tiles");
    }

    private static BufferedImage read(String filename) throws Exception {
        String path = "/assets/maple_core/textures/gui/" + filename;
        try (InputStream input = GlyphAtlasTest.class.getResourceAsStream(path)) {
            assertNotNull(input, "Missing glyph atlas resource " + path);
            BufferedImage image = ImageIO.read(input);
            assertNotNull(image, "Unreadable glyph atlas resource " + path);
            return image;
        }
    }

    private static void assertAtlasDimensions(BufferedImage image, int density) {
        int expected = GRID * BASE_CELL * density;
        assertEquals(expected, image.getWidth(), density + "x atlas width");
        assertEquals(expected, image.getHeight(), density + "x atlas height");
        assertEquals(BufferedImage.TYPE_4BYTE_ABGR, image.getType(), "PNG must retain alpha transparency");
    }

    private static Bounds bounds(BufferedImage image, int index, int cellSize) {
        int originX = (index % GRID) * cellSize, originY = (index / GRID) * cellSize;
        int left = cellSize, top = cellSize, right = -1, bottom = -1;
        for (int y = 0; y < cellSize; y++) for (int x = 0; x < cellSize; x++) {
            if ((image.getRGB(originX + x, originY + y) >>> 24) == 0) continue;
            left = Math.min(left, x); top = Math.min(top, y); right = Math.max(right, x); bottom = Math.max(bottom, y);
        }
        if (right < 0) return new Bounds(0, 0, 0, 0, false);
        return new Bounds(left / (double) cellSize, top / (double) cellSize,
            (right + 1) / (double) cellSize, (bottom + 1) / (double) cellSize, true);
    }

    private static int components(BufferedImage image, int index, int cellSize) {
        int originX = (index % GRID) * cellSize, originY = (index / GRID) * cellSize;
        boolean[] visited = new boolean[cellSize * cellSize];
        int count = 0;
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int y = 0; y < cellSize; y++) for (int x = 0; x < cellSize; x++) {
            int at = y * cellSize + x;
            if (visited[at] || (image.getRGB(originX + x, originY + y) >>> 24) < 128) continue;
            count++;
            visited[at] = true;
            queue.add(at);
            while (!queue.isEmpty()) {
                int p = queue.removeFirst(), px = p % cellSize, py = p / cellSize;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int nx = px + dx, ny = py + dy;
                    if (nx < 0 || nx >= cellSize || ny < 0 || ny >= cellSize) continue;
                    int next = ny * cellSize + nx;
                    if (visited[next] || (image.getRGB(originX + nx, originY + ny) >>> 24) < 128) continue;
                    visited[next] = true;
                    queue.add(next);
                }
            }
        }
        return count;
    }

    private static void assertNear(double expected, double actual, int density, String description) {
        assertTrue(Math.abs(expected - actual) <= 1.1 / BASE_CELL,
            description + " differs by more than one base pixel at " + density + "x: " + expected + " vs " + actual);
    }

    private record Bounds(double left, double top, double right, double bottom, boolean present) { }
}
