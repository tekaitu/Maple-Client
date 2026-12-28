package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ItemPhysicsModTest {
    @TempDir Path dir;
    private final ItemPhysicsMod mod = new ItemPhysicsMod();
    private static final long START = 9_000_000_000L, MILLI = 1_000_000;

    @Test void whatLiesStillStaysAsItLies() {
        MapleConfig c = MapleConfig.get(dir);
        for (int ms = 0; ms < 5000; ms += 50) {
            assertEquals(90, mod.angle(c, 1, true, true, START + ms * MILLI));
            assertEquals(0, mod.angle(c, 2, true, false, START + ms * MILLI));
        }
    }

    @Test void whatFallsTumblesAndSettlesOnTheNextSide() {
        MapleConfig c = MapleConfig.get(dir);
        mod.angle(c, 1, false, true, START);
        mod.angle(c, 2, false, false, START);
        assertEquals(120, mod.angle(c, 1, false, true, START + 100 * MILLI), 0.01);
        assertEquals(30, mod.angle(c, 2, false, false, START + 100 * MILLI), 0.01);
        assertEquals(156, mod.angle(c, 1, true, true, START + 150 * MILLI), 0.01, "it does not jump");
        long now = START + 150 * MILLI;
        for (int i = 0; i < 40; i++) {
            now += 20 * MILLI;
            mod.angle(c, 1, true, true, now);
            mod.angle(c, 2, true, false, now);
        }
        assertEquals(270, mod.angle(c, 1, true, true, now), 0.01, "a picture can rest on its face");
        assertEquals(0, mod.angle(c, 2, true, false, now), 0.01, "a block only on its bottom");
        ModSettings.set(c, mod.id(), mod.settings().get(0), "false");
        assertEquals(90, mod.angle(c, 1, false, true, now + 10 * MILLI));
    }

    @Test void theLowestEdgeTouchesTheGround() {
        assertEquals(0.5f, ItemPhysicsMod.lift(0, 0.5f, 0.1f), 0.001);
        assertEquals(0.1f, ItemPhysicsMod.lift(90, 0.5f, 0.1f), 0.001);
        assertEquals(0.1f, ItemPhysicsMod.lift(270, 0.5f, 0.1f), 0.001);
        assertEquals(0.424f, ItemPhysicsMod.lift(135, 0.5f, 0.1f), 0.001);
        float[] numbers = {0.9f, 0.5f, 0.9f, 0.9f, 0.1f, 0.9f};
        int[] at = {0};
        assertEquals(0.12f, ItemPhysicsMod.lowest(() -> numbers[at[0]++], 3), 0.001);
        assertEquals(6, at[0]);
        assertEquals(0, ItemPhysicsMod.lowest(() -> 0, 1));
    }
}
