package dev.mapleclient.core.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CombatTrackerTest {
    private final CombatTracker t = new CombatTracker();

    private void hit(Object target, double reach, long now) {
        t.attacked(target, reach, now);
        t.tick(true, false, now + 50);
        t.tick(false, false, now + 550);
    }

    @Test void onlyHitsThatLandCount() {
        t.attacked("a", 2.5, 0);
        t.tick(false, false, 50);
        assertEquals(0, t.combo(50, 3000), "the target was not hurt yet");
        assertEquals(-1, t.reach(50, 3000));
        t.tick(true, false, 100);
        t.tick(true, false, 150);
        assertEquals(1, t.combo(150, 3000), "one hurt flash is one hit");
        assertEquals(2.5, t.reach(150, 3000));
    }

    @Test void beingHitAnotherTargetOrWaitingEndsTheCombo() {
        hit("a", 2, 0); hit("a", 3, 600);
        assertEquals(2, t.combo(1200, 3000));
        assertEquals(0, t.combo(9000, 3000), "too long ago");
        t.tick(false, true, 1300);
        assertEquals(0, t.combo(1300, 3000), "the player was hit");
        hit("a", 2, 2000); hit("b", 2, 2600);
        assertEquals(1, t.combo(3200, 3000), "a new target starts again");
        t.reset();
        assertNull(t.target());
        assertEquals(0, t.combo(3200, 3000));
    }

    @Test void damageFromSomethingElseLongAfterTheAttackIsNotAHit() {
        t.attacked("a", 2, 0);
        t.tick(true, false, 5000);
        assertEquals(0, t.combo(5000, 3000));
    }

    @Test void reachIsMeasuredToTheNearestPointOfTheBox() {
        assertEquals(0, CombatTracker.distanceToBox(0.5, 0.5, 0.5, 0, 0, 0, 1, 1, 1));
        assertEquals(3, CombatTracker.distanceToBox(-3, 0.5, 0.5, 0, 0, 0, 1, 1, 1));
        assertEquals(5, CombatTracker.distanceToBox(4, 5, 0.5, 0, 0, 0, 1, 1, 1));
    }
}
