package dev.mapleclient.core.player;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ServerNamesTest {
    private static final UUID TEKAI = new UUID(1, 1), BEN = new UUID(2, 2);
    private final ServerNames names = new ServerNames();

    private void look() {
        names.begin();
        names.player(TEKAI, 1, "tekai", 0, 64, 0, 0);
        names.player(BEN, 2, "Ben", 1, 64, 0, 0);
    }

    @Test void aTextWithTheNameAboveThePlayerIsTheirNametag() {
        look();
        names.text(10, "\u00a7c[OWNER] \u00a7ftekai", 0, 66.1, 0, 66.1);
        assertTrue(names.named(1));
        assertFalse(names.named(2));
        assertEquals(TEKAI, names.owner(10));
    }

    @Test void neighboursDontTakeEachOthersNames() {
        look();
        names.text(10, "Ben", 0.4, 66, 0, 66);
        assertEquals(BEN, names.owner(10));
        assertFalse(names.named(1));
    }

    @Test void otherTextsAreLeftAlone() {
        look();
        names.text(10, "Welcome to the lobby", 0, 66, 0, 66);
        names.text(11, "tekai", 6, 66, 0, 66);
        names.text(12, "tekai", 0, 75, 0, 75);
        assertNull(names.owner(10));
        assertNull(names.owner(11));
        assertNull(names.owner(12));
        assertFalse(names.named(1));
    }

    @Test void aLineBelowAnArmorStandsPlaceCountsToo() {
        look();
        names.text(10, "tekai", 0, 63.2, 0, 63.2);
        assertTrue(names.named(1));
    }

    @Test void aNametagMayTrailBehindSomebodyWhoRuns() {
        names.begin();
        names.player(TEKAI, 1, "tekai", 0, 64, 0, 0.28);
        names.text(10, "tekai", 1.9, 66, 0, 66);
        assertTrue(names.named(1));
    }

    @Test void aNewLookForgetsTheOldOne() {
        look();
        for (int i = 0; i < 20; i++) names.text(10 + i, "tekai", 0, 66, 0, 66);
        assertEquals(TEKAI, names.owner(29));
        look();
        assertNull(names.owner(29));
        assertFalse(names.named(1));
    }

    @Test void aSecondNameRisesAboveTheServersHighestLine() {
        look();
        assertEquals(0, names.lift(1, 2));
        names.text(10, "tekai", 0, 66, 0, 66.5);
        names.text(11, "tekai's guild", 0, 65, 0, 65.5);
        assertEquals(0.55, names.lift(1, 2), 1e-9);
        assertEquals(0, names.lift(1, 3));
        assertEquals(0, names.lift(2, 2));
    }

    @Test void theNameMustBeAWholeWord() {
        assertTrue(ServerNames.names("[MVP] tekai", "tekai"));
        assertTrue(ServerNames.names("\u00a7ate\u00a7bkai\u00a7r!", "tekai"));
        assertTrue(ServerNames.names("\u00a7atekai\n20 \u2764", "tekai"));
        assertTrue(ServerNames.names("tekaix tekai", "tekai"));
        assertFalse(ServerNames.names("tekai_2", "tekai"));
        assertFalse(ServerNames.names("xtekai", "tekai"));
        assertFalse(ServerNames.names("x\u00a7atekai", "tekai"));
        assertFalse(ServerNames.names("teka", "tekai"));
        assertFalse(ServerNames.names("tekai\u00a7a2", "tekai"));
        assertFalse(ServerNames.names("", "tekai"));
        assertFalse(ServerNames.names("\u00a7", "tekai"));
    }
}
