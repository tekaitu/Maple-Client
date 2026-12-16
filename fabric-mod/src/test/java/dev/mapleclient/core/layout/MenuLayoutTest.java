package dev.mapleclient.core.layout;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MenuLayoutTest {
    private static final int[][] SIZES = {{284, 160}, {320, 180}, {427, 240}, {480, 270}, {640, 360}, {800, 450}, {960, 540}, {1024, 576}, {600, 450}, {320, 240}};

    @Test void referenceSizeMatchesCleanCenteredComposition() {
        MenuLayout l = new MenuLayout(800, 450, 6, 90, 60);
        assertEquals(1f, l.scale, 0.001f);
        assertEquals(154, l.buttons[0].w());
        assertEquals(25, l.buttons[0].h());
        assertEquals(400, l.buttons[0].x() + l.buttons[0].w() / 2, "button column is centred");
        assertTrue(l.buttons[1].y() - l.buttons[0].y() >= 30, "comfortable vertical spacing");
        assertNull(l.sidebar, "left server rail is removed");
        assertEquals(0, l.partnerTiles.length, "server tiles are removed");
        assertNull(l.banner, "bottom-right spotlight banner is removed");
        assertNull(l.menuCard, "centerpiece enclosing box is removed");
        assertTrue(l.icons[4].right() <= 800 - 6, "icons stay on screen");
        assertNotNull(l.profile);
        assertNotNull(l.bell, "bell sits between profile chip and quick-action icons");
        assertTrue(l.profile.right() < l.bell.x() && l.bell.right() < l.icons[0].x());
        assertTrue(l.quit.right() <= l.buttons[4].x() - 12 && l.quit.bottom() >= 450 - 24, "quit is an unobtrusive bottom-left corner action away from Store");
    }

    @Test void nothingOverlapsOrLeavesTheScreenAtAnySize() {
        for (int[] size : SIZES) {
            int w = size[0], h = size[1];
            MenuLayout l = new MenuLayout(w, h, 6, 80, 60);
            String at = w + "x" + h;
            for (MenuLayout.Rect r : l.buttons) assertInside(r, w, h, at);
            assertInside(l.quit, w, h, at);
            assertInside(l.logoMark, w, h, at);
            for (MenuLayout.Rect r : l.icons) assertInside(r, w, h, at);
            assertNull(l.sidebar, at + " no rail");
            assertNull(l.banner, at + " no spotlight banner");
            assertNull(l.menuCard, at + " unboxed stack");
            assertTrue(l.versionY + 9 <= h, at + " version text fits");
            for (int i = 1; i < l.buttons.length; i++) assertFalse(l.buttons[i].intersects(l.buttons[i - 1]), at + " buttons overlap");
            for (MenuLayout.Rect r : l.buttons) assertFalse(l.quit.intersects(r), at + " quit overlaps main button");
            assertTrue(l.logoMark.bottom() <= l.buttons[0].y(), at + " logo above the buttons");
            for (MenuLayout.Rect i : l.icons) for (MenuLayout.Rect b : l.buttons) assertFalse(i.intersects(b), at + " icon overlaps buttons");
            if (l.bell != null) {
                assertInside(l.bell, w, h, at);
                assertFalse(l.bell.intersects(l.icons[0]), at + " bell vs icons");
                assertFalse(l.bell.intersects(l.logoMark), at + " bell vs logo");
                if (l.profile != null) assertFalse(l.bell.intersects(l.profile), at + " bell vs profile");
            }
            if (l.profile != null) {
                assertFalse(l.profile.intersects(l.icons[0]), at);
                assertFalse(l.profile.intersects(l.logoMark), at + " profile vs logo");
                assertInside(l.profile, w, h, at);
            }
            for (MenuLayout.Rect i : l.icons) assertFalse(i.intersects(l.logoMark), at + " icon vs logo");
            if (l.logoText) {
                for (MenuLayout.Rect i : l.icons) {
                    assertFalse(i.x() < l.logoTextX + 80 && i.right() > l.logoTextX && i.y() < l.logoMark.bottom() && i.bottom() > l.logoMark.y(), at + " icon vs wordmark");
                }
            }
        }
    }

    @Test void profileChipAccommodatesEnlargedRoleLeafAndName() {
        MenuLayout l = new MenuLayout(800, 450, 4, 80, 80);
        assertNotNull(l.profile);
        assertTrue(l.profile.w() >= 100);
        assertInside(l.profile, 800, 450, "800x450");
        assertFalse(l.profile.intersects(l.icons[0]));
    }

    @Test void rectCenterMatchesMidpoint() {
        MenuLayout.Rect r = new MenuLayout.Rect(10, 20, 40, 18);
        assertEquals(30, r.centerX());
        assertEquals(29, r.centerY());
    }

    private static void assertInside(MenuLayout.Rect r, int w, int h, String at) {
        assertTrue(r.x() >= 0 && r.y() >= 0 && r.right() <= w && r.bottom() <= h, at + " rect out of bounds: " + r);
    }
}
