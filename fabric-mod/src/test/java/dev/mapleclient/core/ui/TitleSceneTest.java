package dev.mapleclient.core.ui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TitleSceneTest {
    private record Picture(int width, int height, boolean clear, boolean solid, boolean dark) { }

    private static final class Scene extends TitleScene<Picture> {
        final List<Picture> uploaded = new ArrayList<>();
        final AtomicInteger open = new AtomicInteger();
        int animated, deleted;

        @Override protected int animate(float width, float height, float seconds, float x, float y) { return animated; }
        @Override protected Picture prepare(int width, int height, int[] argb) {
            assertEquals(width * height, argb.length);
            boolean clear = false, solid = false, dark = false;
            for (int pixel : argb) { clear |= pixel >>> 24 == 0; solid |= pixel >>> 24 == 255; dark |= pixel >>> 24 == 0 && (pixel & 0xFFFFFF) == 0; }
            open.incrementAndGet();
            return new Picture(width, height, clear, solid, dark);
        }
        @Override protected void upload(int index, Picture picture) {
            assertEquals(uploaded.size(), index);
            uploaded.add(picture);
            open.decrementAndGet();
        }
        @Override protected void discard(Picture picture) { open.decrementAndGet(); }
        @Override protected void delete() { deleted++; uploaded.clear(); }

        int until(int pixels) throws InterruptedException {
            for (int i = 0; i < 2000; i++) {
                int before = uploaded.size(), count = next(640, 360, pixels, 0, 0, true);
                assertTrue(uploaded.size() <= before + 1, "at most one picture per frame");
                if (count > 0) return count;
                assertEquals(0f, opacity());
                Thread.sleep(5);
            }
            throw new AssertionError("the pictures were never read");
        }
    }

    @Test void theLayersRestWithoutAnEngineAndCoverTheScreen() throws InterruptedException {
        Scene scene = new Scene();
        int count = scene.until(1920);
        float drawn = 0;
        boolean[] reached = new boolean[640 * 360];
        for (int i = 0; i < count * TitleScene.QUAD; i += TitleScene.QUAD) {
            float[] q = java.util.Arrays.copyOfRange(scene.quads, i, i + TitleScene.QUAD);
            // At rest a picture fills this screen exactly.
            assertArrayEquals(new float[] {q[10] * 640, q[11] * 360, q[10] * 640, q[13] * 360, q[12] * 640, q[13] * 360, q[12] * 640, q[11] * 360}, java.util.Arrays.copyOfRange(q, 2, 10), 1e-2f);
            drawn += (q[12] - q[10]) * (q[13] - q[11]);
            for (int y = Math.round(q[3]); y < Math.round(q[7]); y++) for (int x = Math.round(q[2]); x < Math.round(q[6]); x++) reached[y * 640 + x] = true;
        }
        for (boolean pixel : reached) assertTrue(pixel, "every pixel is drawn");
        assertTrue(drawn < 1.9f, "the empty and hidden parts are left out: " + drawn);
        System.out.println("The title background covers the screen " + drawn + " times with " + count + " quads");
        assertEquals(TitleScene.IMAGES, scene.uploaded.size());
        assertTrue(scene.uploaded.get(0).solid && !scene.uploaded.get(0).clear, "the far layer has no holes");
        assertTrue(scene.uploaded.get(1).clear && scene.uploaded.get(1).solid);
        assertTrue(scene.uploaded.get(2).clear && scene.uploaded.get(2).solid);
        scene.next(400, 400, 1920, 0, 0, false);
        assertArrayEquals(new float[] {0.21875f, 0, 0.78125f, 1}, java.util.Arrays.copyOfRange(scene.frame, 10, 14), 1e-5f);
    }

    @Test void theEngineMovesItOnlyWithAnimations() throws InterruptedException {
        Scene scene = new Scene();
        java.util.Arrays.fill(scene.frame, TitleScene.SPRITES);
        scene.animated = 41;
        assertEquals(41, scene.until(1920));
        assertEquals(TitleScene.SPRITES, scene.quads[0]);
        scene.next(640, 360, 1920, 0, 0, false);
        assertEquals(TitleScene.FAR, scene.quads[0]);
    }

    @Test void whatIsBehindASolidPartIsLeftOutWithRoomToMove() {
        int width = 64, height = 36;
        int[] back = new int[width * height], front = new int[width * height];
        java.util.Arrays.fill(back, 0xFF112233);
        for (int i = width * height / 2; i < front.length; i++) front[i] = 0xFF445566;
        byte[] behind = TitleScene.cells(width, height, back), before = TitleScene.cells(width, height, front);
        // The lower half is solid from row 10 (its pixels reach into row 9), and one more row stays as room.
        float[] far = TitleScene.parts(behind, before);
        assertEquals(4, far.length);
        assertEquals(0f, far[1]);
        assertTrue(far[3] > 0.5f && far[3] < 0.7f, "drawn down to " + far[3]);
        float[] near = TitleScene.parts(before);
        assertTrue(near[1] > 0.35f && near[1] <= 0.5f && near[3] == 1f);
    }

    @Test void aSmallWindowGetsSmallPicturesUntilItGrows() throws InterruptedException {
        Scene scene = new Scene();
        scene.until(854);
        int small = scene.uploaded.get(0).width;
        assertTrue(scene.uploaded.get(1).clear && !scene.uploaded.get(1).dark, "clear parts keep a colour, or edges get a dark line");
        scene.until(1920);
        assertEquals(small * 2, scene.uploaded.get(0).width);
        assertEquals(1, scene.deleted);
        scene.until(854);
        assertEquals(1, scene.deleted, "it does not shrink again");
    }

    @Test void releasingWhileReadingLosesNothing() throws InterruptedException {
        Scene scene = new Scene();
        scene.next(640, 360, 854, 0, 0, true);
        scene.release();
        for (int i = 0; i < 400 && (scene.open.get() != 0 || i < 100); i++) Thread.sleep(5);
        assertEquals(0, scene.open.get());
        assertTrue(scene.until(854) > 0);
    }
}
