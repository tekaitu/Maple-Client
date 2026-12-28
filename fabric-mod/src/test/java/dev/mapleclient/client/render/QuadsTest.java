package dev.mapleclient.client.render;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuadsTest {
    private static float[] quad(float x0, float y0, float x1, float y1) { return new float[] {x0, y0, x1, y1, 0, 0, 1, 1}; }

    @Test void theAreaCoversEveryPixelAtEveryScale() {
        for (int scale = 1; scale <= 6; scale++) {
            Matrix3x2f pose = new Matrix3x2f().scale(1f / scale, 1f / scale);
            for (int from = 0; from < 40; from++) for (int to = from + 1; to < 80; to++) {
                ScreenRectangle area = Quads.bounds(quad(from, from, to, to), pose);
                assertEquals(from / scale, area.left(), "left of " + from + " to " + to + " at " + scale);
                assertEquals((to + scale - 1) / scale, area.right(), "right of " + from + " to " + to + " at " + scale);
                assertEquals(area.left(), area.top());
                assertEquals(area.right(), area.bottom());
            }
        }
    }

    @Test void severalRectanglesShareOneArea() {
        float[] both = new float[16];
        System.arraycopy(quad(5, 20, 10, 22), 0, both, 0, 8);
        System.arraycopy(quad(1, 21, 6, 30), 0, both, 8, 8);
        assertEquals(new ScreenRectangle(1, 20, 9, 10), Quads.bounds(both, new Matrix3x2f()));
    }

    @Test void movedTurnedAndTinyRectanglesKeepAnArea() {
        assertEquals(new ScreenRectangle(100, 50, 8, 4), Quads.bounds(quad(0, 0, 4, 2), new Matrix3x2f().translate(100, 50).scale(2)));
        ScreenRectangle turned = Quads.bounds(quad(0, 0, 10, 4), new Matrix3x2f().rotate((float) Math.PI / 2));
        assertEquals(new ScreenRectangle(-4, 0, 4, 10), turned);
        ScreenRectangle tiny = Quads.bounds(quad(3, 3, 3.005f, 3.005f), new Matrix3x2f());
        assertTrue(tiny.width() >= 1 && tiny.height() >= 1);
    }
}
