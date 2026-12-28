package dev.mapleclient.client.ui;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MapleProfileMenuTest {
    @Test void neverCoversItsButton() {
        for (Rect button : new Rect[] {new Rect(200, 5, 62, 18), new Rect(500, 180, 142, 24), new Rect(500, 300, 142, 24), new Rect(320, 120, 142, 24)}) {
            int screenW = Math.max(320, button.right() + 14), screenH = button.y() == 120 ? 235 : 360;
            Rect menu = MapleProfileMenu.place(button, 204, 157, screenW, screenH);
            assertFalse(menu.intersects(button), menu + " " + button);
            assertTrue(menu.x() >= 0 && menu.y() >= 0 && menu.right() <= screenW && menu.bottom() <= screenH);
            assertEquals(157, menu.h());
        }
    }
}
