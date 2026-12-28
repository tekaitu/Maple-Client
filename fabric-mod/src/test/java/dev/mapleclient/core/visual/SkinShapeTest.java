package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.visual.SkinShape.Part;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SkinShapeTest {
    private static final int S = SkinShape.STRIDE;
    @TempDir Path dir;

    private static int[] skin(int x, int y, int width, int height) {
        int[] pixels = new int[64 * 64];
        for (int j = y; j < y + height; j++) for (int i = x; i < x + width; i++) pixels[j * 64 + i] = 0xFF336699;
        return pixels;
    }

    private static float lowest(float[] corners, int number) {
        float value = Float.MAX_VALUE;
        for (int i = number; i < corners.length; i += S) value = Math.min(value, corners[i]);
        return value;
    }

    private static float highest(float[] corners, int number) {
        float value = -Float.MAX_VALUE;
        for (int i = number; i < corners.length; i += S) value = Math.max(value, corners[i]);
        return value;
    }

    @Test void anUnpaintedLayerHasNoShape() {
        SkinShape shape = new SkinShape(new int[64 * 64], false, 0.6f);
        assertEquals(0, shape.sides());
        for (Part part : Part.values()) assertEquals(0, shape.corners(part).length);
        int[] faint = new int[64 * 64];
        java.util.Arrays.fill(faint, 0x19FFFFFF);
        assertEquals(0, new SkinShape(faint, false, 0.6f).sides(), "the game does not draw such faint pixels either");
        assertThrows(IllegalArgumentException.class, () -> new SkinShape(new int[64 * 32], false, 0.6f));
    }

    @Test void aFullyPaintedLayerIsAPlainBox() {
        SkinShape shape = new SkinShape(skin(0, 0, 64, 64), false, 0.5f);
        assertEquals(6 * Part.values().length, shape.sides());
        float[] hat = shape.corners(Part.HAT);
        float[] from = {-4.75f / 16, -8.75f / 16, -4.75f / 16}, to = {4.75f / 16, 0.75f / 16, 4.75f / 16};
        for (int axis = 0; axis < 3; axis++) {
            assertEquals(from[axis], lowest(hat, axis), 1e-5);
            assertEquals(to[axis], highest(hat, axis), 1e-5);
        }
    }

    @Test void slimArmsAreNarrower() {
        int[] skin = skin(0, 0, 64, 64);
        float wide = 0.53f - 0.06f;
        SkinShape classic = new SkinShape(skin, false, 0.5f), slim = new SkinShape(skin, true, 0.5f);
        assertEquals((-3 - wide) / 16, lowest(classic.corners(Part.RIGHT_SLEEVE), 0), 1e-5);
        assertEquals((-2 - wide) / 16, lowest(slim.corners(Part.RIGHT_SLEEVE), 0), 1e-5);
        assertEquals((3 + wide) / 16, highest(classic.corners(Part.LEFT_SLEEVE), 0), 1e-5);
        assertEquals((2 + wide) / 16, highest(slim.corners(Part.LEFT_SLEEVE), 0), 1e-5);
    }

    @Test void onePixelIsABlockThatStandsOut() {
        // The third pixel from the left and the second from the top of the face.
        SkinShape shape = new SkinShape(skin(40 + 2, 8 + 1, 1, 1), false, 0.75f);
        float[] hat = shape.corners(Part.HAT);
        assertEquals(5, shape.sides(), "its front and four edges");
        // The game's face looks to -z, with the skin's left at -x.
        assertEquals(-4 / 16f, highest(hat, 2), 1e-5, "it starts at the head");
        assertEquals(-4.95f / 16, lowest(hat, 2), 1e-5);
        assertTrue(lowest(hat, 0) >= -2.5f / 16 && highest(hat, 0) <= -1 / 16f, "it stays in its place");
        assertTrue(lowest(hat, 1) >= -8 / 16f && highest(hat, 1) <= -5.9f / 16);
        for (int i = 0; i < hat.length; i += S) {
            assertTrue(hat[i + 3] * 64 >= 42 && hat[i + 3] * 64 <= 43 && hat[i + 4] * 64 >= 9 && hat[i + 4] * 64 <= 10, "it only has its own colour");
        }
    }

    /** Every pixel of the layer is where the game's flat box has it. */
    @Test void sidesMatchTheGamesModel() {
        // Skin x and y of a pixel of the jacket, and the direction its surface faces.
        int[][] sides = {{16, 36, -1, 0, 0}, {28, 36, 1, 0, 0}, {20, 32, 0, -1, 0}, {28, 32, 0, 1, 0}, {20, 36, 0, 0, -1}, {32, 36, 0, 0, 1}};
        // Where the upper left pixel of each side is, in pixels from the box's first corner.
        float[][] middle = {{0, 0.5f, 3.5f}, {8, 0.5f, 0.5f}, {0.5f, 0, 3.5f}, {0.5f, 12, 3.5f}, {0.5f, 0.5f, 0}, {7.5f, 0.5f, 4}};
        for (int side = 0; side < sides.length; side++) {
            float[] jacket = new SkinShape(skin(sides[side][0], sides[side][1], 1, 1), false, 0.3f).corners(Part.JACKET);
            boolean found = false;
            for (int quad = 0; quad < jacket.length; quad += 4 * S) {
                boolean surface = true;
                for (int axis = 0; axis < 3; axis++) surface &= Math.abs(jacket[quad + 5 + axis] - sides[side][2 + axis]) < 1e-4;
                if (!surface) continue;
                found = true;
                float[] at = new float[3];
                for (int k = 0; k < 4; k++) for (int axis = 0; axis < 3; axis++) at[axis] += jacket[quad + k * S + axis] * 4;
                for (int axis = 0; axis < 3; axis++) assertEquals(middle[side][axis] - new int[] {4, 0, 2}[axis], at[axis], 0.31, "side " + side + " axis " + axis);
            }
            assertTrue(found, "side " + side + " faces outwards");
        }
    }

    /** Whatever is painted, the shape has no holes apart from the side that lies on the body, and all of it is seen from outside. */
    @Test void shapesAreClosed() {
        Random random = new Random(7);
        for (int round = 0; round < 20; round++) {
            int[] pixels = new int[64 * 64];
            for (int i = 0; i < pixels.length; i++) if (random.nextInt(10) < 1 + round % 9) pixels[i] = -1;
            SkinShape shape = new SkinShape(pixels, round % 2 == 0, 0.6f);
            for (Part part : Part.values()) {
                float[] c = shape.corners(part);
                // A closed surface pushes equally in all directions, except for what is open towards the body. So compare with the flat rectangles.
                double[] push = new double[3];
                for (int quad = 0; quad < c.length; quad += 4 * S) {
                    double[] area = area(c, quad);
                    double size = Math.sqrt(area[0] * area[0] + area[1] * area[1] + area[2] * area[2]);
                    assertTrue(size > 0);
                    for (int axis = 0; axis < 3; axis++) {
                        assertEquals(area[axis] / size, c[quad + 5 + axis], 1e-3, "the direction fits the corners");
                        push[axis] += area[axis];
                    }
                }
                double[] body = body(pixels, part, round % 2 == 0);
                for (int axis = 0; axis < 3; axis++) assertEquals(body[axis], push[axis] * 256, 0.02, part + " axis " + axis);
            }
        }
    }

    private static double[] area(float[] c, int quad) {
        double[] d = new double[6], out = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            d[axis] = c[quad + 2 * S + axis] - c[quad + axis];
            d[3 + axis] = c[quad + 3 * S + axis] - c[quad + S + axis];
        }
        for (int axis = 0; axis < 3; axis++) out[axis] = (d[(axis + 1) % 3] * d[3 + (axis + 2) % 3] - d[(axis + 2) % 3] * d[3 + (axis + 1) % 3]) / 2;
        return out;
    }

    /** How many painted pixels lie on each side of the body, as a direction. */
    private static double[] body(int[] pixels, Part part, boolean slim) {
        int[] at = {32, 0, 16, 32, 40, 32, 48, 48, 0, 32, 0, 48};
        int u = at[part.ordinal() * 2], v = at[part.ordinal() * 2 + 1];
        int w = part == Part.HAT || part == Part.JACKET ? 8 : slim && part.name().endsWith("SLEEVE") ? 3 : 4, h = part == Part.HAT ? 8 : 12, d = part == Part.HAT ? 8 : 4;
        return new double[] {
            count(pixels, u + d + w, v + d, d, h) - count(pixels, u, v + d, d, h),
            count(pixels, u + d + w, v, w, d) - count(pixels, u + d, v, w, d),
            count(pixels, u + 2 * d + w, v + d, w, h) - count(pixels, u + d, v + d, w, h)};
    }

    private static int count(int[] pixels, int x, int y, int width, int height) {
        int count = 0;
        for (int j = y; j < y + height; j++) for (int i = x; i < x + width; i++) if (pixels[j * 64 + i] != 0) count++;
        return count;
    }

    @Test void coloursStayOnTheirPixels() {
        // Two pixels beside each other share one edge at the top; each half of it keeps its colour.
        float[] hat = new SkinShape(skin(40 + 2, 8 + 3, 2, 1), false, 0.6f).corners(Part.HAT);
        Map<Float, Float> places = new HashMap<>();
        for (int i = 0; i < hat.length; i += S) if (hat[i + 3] * 64 % 1 == 0) {
            float x = Math.round(hat[i] * 16 / 1.2f * 100), u = hat[i + 3] * 64;
            assertTrue(u >= 42 && u <= 44);
            assertTrue(u == 43 || (u == 42) == (x < -80), "x " + x + " has the colour at " + u);
            places.put(u, x);
        }
        assertEquals(2, places.size());
    }

    @Test void theModDecidesWhoIsRaised() {
        MapleConfig c = MapleConfig.get(dir);
        SkinLayersMod mod = new SkinLayersMod();
        assertFalse(mod.near(c, 1));
        assertFalse(mod.hand(c));
        mod.setEnabled(c, true);
        assertEquals(0.6f, mod.depth(c), 1e-6);
        assertTrue(mod.near(c, 24 * 24));
        assertFalse(mod.near(c, 25 * 25));
        assertTrue(mod.hand(c));
        ModSettings.set(c, mod.id(), mod.settings().get(2), "false");
        assertFalse(mod.hand(c));
        assertTrue(SkinLayersMod.raised(Part.LEFT_SLEEVE, true, true));
        assertFalse(SkinLayersMod.raised(Part.JACKET, true, false));
        assertFalse(SkinLayersMod.raised(Part.HAT, false, true));
        assertTrue(SkinLayersMod.raised(Part.HAT, true, false));
    }
}
