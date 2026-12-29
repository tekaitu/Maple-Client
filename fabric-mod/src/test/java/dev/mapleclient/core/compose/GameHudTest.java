package dev.mapleclient.core.compose;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GameHudTest {
    private final GameHud hud = new GameHud();
    private long now = 1000;

    /** One frame in which the game draws the sidebar with this left edge, or not at all when it is negative. */
    private void frame(int left, int millis) {
        if (left >= 0) {
            hud.drawn(GameArea.SIDEBAR, left, 60, 400, 70);
            hud.drawn(GameArea.SIDEBAR, left, 70, 400, 130);
        }
        hud.beginFrame(now += millis);
    }

    @Test void partsAddUpToOneArea() {
        assertFalse(hud.there(GameArea.SIDEBAR));
        frame(320, 16);
        assertTrue(hud.there(GameArea.SIDEBAR));
        assertEquals(320, hud.left(GameArea.SIDEBAR));
        assertEquals(60, hud.top(GameArea.SIDEBAR));
        assertEquals(130, hud.bottom(GameArea.SIDEBAR));
    }

    @Test void aScoreboardThatChangesItsWidthEverySecondStandsStill() {
        frame(320, 16);
        frame(310, 16);
        assertEquals(310, hud.left(GameArea.SIDEBAR), "it grows at once");
        int revision = hud.revision();
        for (int i = 0; i < 20; i++) { frame(320, 500); frame(310, 500); }
        assertEquals(310, hud.left(GameArea.SIDEBAR));
        assertEquals(revision, hud.revision(), "nothing has to be worked out again");
    }

    @Test void itShrinksAndLeavesAfterAMoment() {
        frame(300, 16);
        frame(320, 16);
        assertEquals(300, hud.left(GameArea.SIDEBAR));
        frame(320, 1300);
        assertEquals(320, hud.left(GameArea.SIDEBAR));
        frame(-1, 100);
        assertTrue(hud.there(GameArea.SIDEBAR));
        frame(-1, 1300);
        assertFalse(hud.there(GameArea.SIDEBAR));
    }

    @Test void whatThePlayerOpensLeavesAtOnce() {
        hud.drawn(GameArea.PLAYER_LIST, 100, 10, 300, 90);
        frame(-1, 16);
        assertTrue(hud.there(GameArea.PLAYER_LIST));
        frame(-1, 16);
        assertFalse(hud.there(GameArea.PLAYER_LIST));
    }

    @Test void theOneOfTheRunningGameWorksToo() {
        GameHud.LIVE.beginFrame(1);
        GameHud.LIVE.clear();
    }

    @Test void anotherServerStartsEmpty() {
        frame(320, 16);
        hud.clear();
        assertFalse(hud.there(GameArea.SIDEBAR));
    }

    @Test void thePlayerListOpensBelowTheBossBarsWhileThereIsRoom() {
        GameHud hud = new GameHud();
        assertEquals(10, hud.listTop(10, 240));
        hud.drawn(GameArea.BOSS_BARS, 60, 0, 260, 36);
        hud.beginFrame(0);
        assertEquals(41, hud.listTop(10, 240));
        hud.drawn(GameArea.BOSS_BARS, 60, 0, 260, 36);
        hud.drawn(GameArea.PLAYER_LIST, 60, 41, 260, 261);
        hud.beginFrame(16);
        assertEquals(18, hud.listTop(10, 240));
        assertEquals(10, hud.listTop(10, 200));
    }
}
