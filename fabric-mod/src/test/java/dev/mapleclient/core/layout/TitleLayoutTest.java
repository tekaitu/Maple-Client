package dev.mapleclient.core.layout;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class TitleLayoutTest {
    @Test void actionsStayWithinTheScreenAndDoNotOverlap() {
        for (int[] size : new int[][] {{285, 160}, {320, 240}, {427, 240}, {320, 215}, {470, 235}, {640, 360}, {480, 270}, {1280, 720}}) for (boolean extra : new boolean[] {false, true}) {
            var layout = new TitleLayout(size[0], size[1], 120, extra);
            assertEquals((layout.leftPanel == null ? 5 : 3) + (extra ? 1 : 0), Arrays.stream(layout.icons).filter(Objects::nonNull).count());
            for (int i = 0; i < layout.buttons.length; i++) {
                Rect button = layout.buttons[i];
                assertTrue(button.x() >= 0 && button.y() >= 0);
                assertTrue(button.right() <= size[0] && button.bottom() <= size[1]);
                for (int j = i + 1; j < layout.buttons.length; j++)
                    assertFalse(button.intersects(layout.buttons[j]), "overlapping actions");
                assertFalse(button.intersects(layout.quit));
            }
            for (Rect icon : layout.icons) {
                if (icon == null) continue;
                assertTrue(icon.x() > layout.bar.x() && icon.right() < layout.bar.right(), "a button outside its bar");
                assertFalse(icon.intersects(layout.bell) || icon.intersects(layout.profile));
                assertTrue(icon.right() <= size[0] && icon.bottom() <= size[1]);
                for (Rect button : layout.buttons) assertFalse(icon.intersects(button));
            }
            if (layout.preview != null) {
                assertTrue(layout.preview.x() >= layout.rightPanel.x());
                assertTrue(layout.preview.bottom() < layout.rightPanel.bottom());
                assertFalse(layout.leftPanel.intersects(layout.rightPanel));
                assertEquals(layout.buttons[0].y(), layout.buttons[3].y(), "the sides line up with the main buttons");
                assertEquals(layout.buttons[1].y(), layout.profile.y());
                assertEquals(layout.settings.y(), layout.buttons[2].y());
                assertFalse(layout.preview.intersects(layout.icons[2]));
                assertFalse(layout.leftPanel.intersects(layout.buttons[0]));
                assertFalse(layout.rightPanel.intersects(layout.buttons[1]));
            }
        }
    }
}
