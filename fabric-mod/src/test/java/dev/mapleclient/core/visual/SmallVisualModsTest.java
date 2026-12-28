package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SmallVisualModsTest {
    @TempDir Path dir;

    @Test void snaplookChangesTheViewOnlyWhenTheKeyDoes() {
        SnapLookMod mod = new SnapLookMod();
        assertFalse(mod.update(true, false));
        assertTrue(mod.update(true, true));
        assertTrue(mod.active());
        assertFalse(mod.update(true, true), "still held");
        assertTrue(mod.update(false, true), "a menu opened, so the view goes back");
        assertFalse(mod.active());
        assertFalse(mod.update(false, true));
    }

    @Test void potionsAreFilledWithTheirColourAtTheChosenStrength() {
        MapleConfig c = MapleConfig.get(dir);
        ShinyPotionsMod mod = new ShinyPotionsMod();
        mod.setEnabled(c, false);
        assertEquals(0, mod.behind(c, 0x12AB34), "off");
        mod.setEnabled(c, true);
        assertEquals(115 << 24 | 0x12AB34, mod.behind(c, 0x12AB34));
        assertEquals(115 << 24 | 0x12AB34, mod.behind(c, 0xFF12AB34), "some versions give the colour with an opacity");
        ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), "strength"), "100");
        assertEquals(0xFF12AB34, mod.behind(c, 0x12AB34));
        ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), "colour"), "false");
        assertEquals(0, mod.behind(c, 0x12AB34));
    }

    @Test void theFillCoversTheItemOnceAndLeavesTheCornersOut() {
        int[][] hits = new int[16][16];
        ShinyPotionsMod.fill((x0, y0, x1, y1, argb) -> { for (int x = x0; x < x1; x++) for (int y = y0; y < y1; y++) hits[x - 3][y - 5]++; }, 3, 5, -1);
        for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++)
            assertEquals((x == 0 || x == 15) && (y == 0 || y == 15) ? 0 : 1, hits[x][y], x + "," + y);
    }
}
