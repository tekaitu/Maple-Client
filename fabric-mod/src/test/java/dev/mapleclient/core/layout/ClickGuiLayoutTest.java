package dev.mapleclient.core.layout;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClickGuiLayoutTest {
    private static final int[][] SIZES = {{854, 480}, {640, 360}, {480, 270}, {427, 240}, {320, 180}, {284, 160}, {960, 540}, {1920, 1080}, {600, 450}, {320, 240}, {400, 600}, {250, 150}};

    @Test void windowIsCentredAndInsideTheScreenAtAnySize() {
        for (int[] s : SIZES) {
            var l = new ClickGuiLayout(s[0], s[1], 0);
            String at = s[0] + "x" + s[1];
            assertInside(l.window, s[0], s[1], at);
            assertEquals(s[0], l.window.x() * 2 + l.window.w(), 1, at + " centred horizontally");
            assertEquals(s[1], l.window.y() * 2 + l.window.h(), 1, at + " centred vertically");
        }
    }

    @Test void reservedTopSpaceStaysFreeAndTheWindowIsCentredInTheRest() {
        for (int[] s : SIZES) {
            int bar = 56;
            if (s[1] < 200) bar = 24;
            var l = new ClickGuiLayout(s[0], s[1], bar);
            String at = s[0] + "x" + s[1];
            assertTrue(l.window.y() >= bar, at + " window starts below the bar");
            assertTrue(l.window.bottom() <= s[1], at + " window inside the screen");
            assertEquals(l.window.y() - bar, s[1] - l.window.bottom(), 1, at + " centred in the space below the bar");
            assertEquals(new ClickGuiLayout(s[0], s[1], 0).window.x(), l.window.x(), at + " horizontal position unchanged");
        }
    }

    @Test void partsStayInsideTheWindowAndDoNotOverlap() {
        for (int[] s : SIZES) {
            var l = new ClickGuiLayout(s[0], s[1], 0);
            String at = s[0] + "x" + s[1];
            for (var r : new ClickGuiLayout.Rect[] {l.content, l.filterBar, l.list, l.pane, l.search, l.favoritesButton, l.profileButton, l.shareButton, l.hudButton})
                assertInside(r, l.window, at);
            assertFalse(l.search.intersects(l.favoritesButton), at + " search/favorites");
            assertFalse(l.favoritesButton.intersects(l.profileButton), at + " favorites/profile");
            assertFalse(l.profileButton.intersects(l.shareButton), at + " profile/share");
            assertFalse(l.shareButton.intersects(l.hudButton), at + " share/hud");
            assertFalse(l.search.intersects(l.shareButton), at + " search/share");
            assertFalse(l.filterBar.intersects(l.search), at + " filterBar/search");
            assertTrue(l.list.y() >= l.search.bottom(), at + " list starts below search");
            assertTrue(l.list.y() >= l.filterBar.bottom(), at + " list starts below filterBar");
            for (var r : new ClickGuiLayout.Rect[] {l.filterBar, l.search, l.favoritesButton, l.profileButton, l.shareButton, l.hudButton, l.list})
                assertInside(r, l.content, at);
            assertTrue(l.list.w() > 20 && l.list.h() > 20, at + " list has room: " + l.list);
            assertTrue(l.search.w() >= 40, at + " search has room: " + l.search.w());
        }
    }

    @Test void layoutAdaptsColumnsToAvailableWidth() {
        var wide = new ClickGuiLayout(854, 480, 0);
        assertTrue(!wide.rail && wide.hudLabel && wide.profileLabel);
        assertEquals(3, wide.columns, "wide mod cards remain large enough for names and controls");
        assertEquals(ClickGuiLayout.DEFAULT_W, wide.window.w());

        var medium = new ClickGuiLayout(480, 270, 0);
        assertEquals(2, medium.columns);

        var narrow = new ClickGuiLayout(320, 180, 0);
        assertTrue(narrow.rail && !narrow.hudLabel && !narrow.profileLabel);
        assertEquals(2, narrow.columns);
    }

    @Test void fixedDesignSizeAdaptsOnlyWhenTheNativeViewportIsSmaller() {
        var standard = new ClickGuiLayout(854, 480, 0);
        assertEquals(ClickGuiLayout.DEFAULT_W, standard.window.w());
        assertEquals(ClickGuiLayout.DEFAULT_H, standard.window.h());
        var largeNativeViewport = new ClickGuiLayout(1920, 1080, 0);
        assertEquals(ClickGuiLayout.DEFAULT_W, largeNativeViewport.window.w());
        assertEquals(ClickGuiLayout.DEFAULT_H, largeNativeViewport.window.h());
        var compact = new ClickGuiLayout(320, 180, 0);
        assertEquals(308, compact.window.w());
        assertEquals(168, compact.window.h());
        assertInside(compact.window, 320, 180, "compact native viewport");
    }

    @Test void sidebarAppearsOnlyWhenTallEnoughForNavigationAndFooter() {
        var shortWide = new ClickGuiLayout(854, 260, 0);
        assertEquals(0, shortWide.sidebar.w(), "short window hides sidebar instead of overlapping footer");

        var tallWide = new ClickGuiLayout(854, 320, 0);
        assertTrue(tallWide.sidebar.w() >= 116, "sidebar visible when window meets 262px height");
        assertTrue(tallWide.sidebar.h() >= 242, "sidebar height leaves space for 7 actions and footer");
        assertInside(tallWide.sidebar, tallWide.window, "sidebar inside window");
        assertFalse(tallWide.sidebar.intersects(tallWide.content), "sidebar separate from content");
    }

    @Test void rectCenterMatchesMidpoint() {
        ClickGuiLayout.Rect r = new ClickGuiLayout.Rect(12, 24, 46, 16);
        assertEquals(35, r.centerX());
        assertEquals(32, r.centerY());
    }

    private static void assertInside(ClickGuiLayout.Rect r, int w, int h, String at) {
        assertTrue(r.x() >= 0 && r.y() >= 0 && r.right() <= w && r.bottom() <= h, at + " rect outside " + w + "x" + h + ": " + r);
    }

    private static void assertInside(ClickGuiLayout.Rect r, ClickGuiLayout.Rect win, String at) {
        assertTrue(r.x() >= win.x() && r.y() >= win.y() && r.right() <= win.right() && r.bottom() <= win.bottom(), at + " rect outside " + win + ": " + r);
    }
}
