package dev.mapleclient.core.layout;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SocialLayoutTest {
    /** Width and height of the page below the top bar. */
    private static final int[][] SIZES = {{304, 137}, {304, 197}, {404, 200}, {456, 240}, {616, 301}, {780, 400}};

    @Test void friendsAndTheOpenChatShareAWidePage() {
        SocialLayout l = new SocialLayout(10, 47, 780, 400, true);
        assertTrue(l.split);
        assertTrue(l.friendsPanel.right() < l.chatWindow.x(), "friends sit left of the open chat");
        assertEquals(l.chatWindow.w() - 16, l.chatHeader.w(), "the chat uses its whole panel");
        assertEquals(l.chatFeed.w(), l.chatHeader.w());
        assertEquals(0, l.recentStrip.h(), "the friends panel already lists the chats");
        assertTrue(l.tab(0).w() >= 50, "words fit on the tabs");
    }

    @Test void everythingStaysInsideItsPanelWithoutOverlap() {
        for (int[] size : SIZES) for (boolean older : new boolean[] {false, true}) {
            SocialLayout l = new SocialLayout(8, 35, size[0], size[1], older);
            MenuLayout.Rect[] friends = {l.selfCard, l.searchBar, l.sectionTabs, l.friendsList};
            MenuLayout.Rect[] chat = {l.chatHeader, l.chatFeed, l.chatComposer, l.sendBtn};
            for (MenuLayout.Rect r : friends) assertContains(l.friendsPanel, r);
            for (MenuLayout.Rect r : chat) assertContains(l.chatWindow, r);
            for (MenuLayout.Rect[] group : new MenuLayout.Rect[][] {friends, chat})
                for (int a = 0; a < group.length; a++) for (int b = 0; b < a; b++) assertFalse(group[a].intersects(group[b]), group[a] + " " + group[b] + " at " + size[0] + "x" + size[1]);
            for (int i = 0; i < SocialLayout.SECTIONS; i++) {
                assertContains(l.sectionTabs, l.tab(i));
                for (int k = 0; k < i; k++) assertFalse(l.tab(i).intersects(l.tab(k)));
            }
            assertContains(l.stage, l.friendsPanel);
            assertContains(l.stage, l.chatWindow);
        }
    }

    @Test void smallPagesKeepRoomForTheList() {
        SocialLayout l = new SocialLayout(8, 35, 304, 137, false);
        assertFalse(l.split);
        assertTrue(l.iconTabs);
        assertTrue(l.friendsList.h() >= 50, "at least one and a half friends are visible, not " + l.friendsList.h());
        assertTrue(l.chatFeed.h() >= 50);
        assertTrue(new SocialLayout(8, 35, 404, 197, false).recentStrip.h() > 6, "a single chat offers the others");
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
