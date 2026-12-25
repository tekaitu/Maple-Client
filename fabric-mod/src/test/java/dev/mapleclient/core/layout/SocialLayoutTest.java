package dev.mapleclient.core.layout;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SocialLayoutTest {
    private static final int[][] SIZES = {{320, 200}, {420, 260}, {480, 300}, {640, 360}, {800, 450}, {960, 540}};

    @Test void desktopSizeDocksFriendsLeftAndChatWindowCenterRight() {
        SocialLayout l = new SocialLayout(800, 450, 56, true);
        assertTrue(l.split);
        assertFalse(l.friendsPanel.intersects(l.chatWindow));
        assertTrue(l.friendsPanel.right() < l.chatWindow.x(), "friends navigation rail sits left of the active conversation");
        assertContains(l.friendsPanel, l.selfCard);
        assertContains(l.selfCard, l.statusToggle);
        assertContains(l.friendsPanel, l.searchBar);
        assertContains(l.friendsPanel, l.sectionTabs);
        assertContains(l.friendsPanel, l.friendsList);
        assertContains(l.chatWindow, l.convsRail);
        assertContains(l.chatWindow, l.chatHeader);
        assertContains(l.chatWindow, l.chatFeed);
        assertContains(l.chatWindow, l.chatComposer);
        assertContains(l.chatWindow, l.sendBtn);
        assertFalse(l.convsRail.intersects(l.chatHeader));
        assertFalse(l.convsRail.intersects(l.chatFeed));
        assertFalse(l.chatComposer.intersects(l.sendBtn));
        assertFalse(l.chatFeed.intersects(l.chatComposer));
    }

    @Test void narrowSizesCollapseCleanlyAndStayWithinBounds() {
        for (int[] s : SIZES) {
            int w = s[0], h = s[1];
            SocialLayout l = new SocialLayout(w, h, 36, false);
            assertInside(l.stage, w, h);
            assertInside(l.friendsPanel, w, h);
            assertInside(l.chatWindow, w, h);
            assertInside(l.notificationsDrawer, w, h);
            assertContains(l.friendsPanel, l.friendsList);
            assertContains(l.chatWindow, l.chatFeed);
            assertContains(l.chatWindow, l.chatComposer);
            assertContains(l.chatWindow, l.sendBtn);
        }
        SocialLayout narrow = new SocialLayout(320, 200, 36, false);
        assertFalse(narrow.split);
        assertTrue(narrow.recentStrip.h() > 6, "narrow single-pane shows recent switcher strip");
    }

    @Test void recentSwitcherStripCollapsesWhenThreadRailIsShown() {
        SocialLayout desktop = new SocialLayout(800, 450, 56, false);
        assertTrue(desktop.chatWindow.w() >= 340);
        assertEquals(0, desktop.recentStrip.h(), "thread rail replaces switcher strip on wide chat pane");
    }

    @Test void clampedPopoverStaysInsideViewport() {
        MenuLayout.Rect p = SocialLayout.clampedPopover(780, 430, 140, 120, 800, 450);
        assertInside(p, 800, 450);
    }

    private static void assertInside(MenuLayout.Rect r, int w, int h) {
        assertTrue(r.x() >= 0 && r.y() >= 0 && r.right() <= w && r.bottom() <= h, "Out of bounds: " + r + " in " + w + "x" + h);
    }

    private static void assertContains(MenuLayout.Rect outer, MenuLayout.Rect inner) {
        assertTrue(inner.x() >= outer.x() && inner.y() >= outer.y() && inner.right() <= outer.right() && inner.bottom() <= outer.bottom(),
            outer + " should contain " + inner);
    }
}
