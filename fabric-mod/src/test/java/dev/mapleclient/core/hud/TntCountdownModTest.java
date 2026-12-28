package dev.mapleclient.core.hud;

import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.visual.TntCountdownMod;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TntCountdownModTest {
    private final TestContext game = new TestContext();

    private TntCountdownMod mod(boolean fuseKnown) {
        TntCountdownMod mod = new TntCountdownMod(fuseKnown);
        assertFalse(mod.enabled(game.config));
        mod.setEnabled(game.config, true);
        return mod;
    }
    private void set(TntCountdownMod mod, String key, String value) { ModSettings.set(game.config, mod.id(), ModSettings.find(mod.settings(), key), value); }
    private void tnt(int id, double x, double z, double left) { game.tnt.add(new double[] {id, x, 0, z, left}); }
    private TestContext.Rec draw(TntCountdownMod mod) {
        TestContext.Rec out = new TestContext.Rec();
        mod.draw(out, game);
        assertEquals(0, out.depth);
        return out;
    }

    @Test void everyFuseIsWrittenAboveItsTnt() {
        TntCountdownMod mod = mod(true);
        tnt(1, 0, 5, 41);
        tnt(2, 3, 10, 79.5);
        tnt(3, -3, 6, -0.5);
        TestContext.Rec out = draw(mod);
        assertEquals(List.of("4.0 s", "0.0 s", "2.1 s"), out.texts, "the farthest first");
        assertEquals(0xFF55FF55, out.textColors.get(0));
        assertEquals(0xFFFF4B4B, out.textColors.get(1));
        assertEquals(3, out.fills);
        set(mod, "background", "false");
        set(mod, "colors", "My colour");
        set(mod, "color", "#123456");
        out = draw(mod);
        assertEquals(0, out.fills);
        assertEquals(List.of(0xFF123456, 0xFF123456, 0xFF123456), out.textColors);
        mod.setEnabled(game.config, false);
        assertTrue(draw(mod).texts.isEmpty());
    }

    @Test void onlyTntThatIsInSightAndNearCounts() {
        TntCountdownMod mod = mod(true);
        tnt(1, 0, 5, 40);
        tnt(2, 2, -5, 40);
        tnt(3, 2, 70, 40);
        assertEquals(List.of("2.0 s"), draw(mod).texts);
        game.hidden = at -> at[2] == 5;
        assertTrue(draw(mod).texts.isEmpty());
    }

    @Test void aPileSharesOneLabelWithTheShortestFuse() {
        TntCountdownMod mod = mod(true);
        for (int i = 0; i < 200; i++) tnt(i, 0.001 * i, 5, 60 - i % 20);
        assertEquals(List.of("2.1 s x200"), draw(mod).texts);
        game.tnt.clear();
        for (int i = 0; i < 60; i++) tnt(i, i - 30, 5, 60);
        assertEquals(24, draw(mod).texts.size(), "many piles show the nearest");
    }

    @Test void withoutAKnownFuseThePlayerSetsItsLength() {
        TntCountdownMod mod = mod(false);
        assertEquals(4, new TntCountdownMod(true).settings().size());
        assertEquals(5, mod.settings().size());
        tnt(1, 0, 5, 80);
        for (int i = 0; i < 3; i++) mod.tick(game);
        assertEquals(List.of("4.0 s"), draw(mod).texts);
        set(mod, "fuse", "50");
        assertEquals(List.of("2.5 s"), draw(mod).texts);
    }

    @Test void tntLitByAnExplosionHasNoCertainTime() {
        TntCountdownMod mod = mod(false);
        tnt(1, 0, 5, 80);
        tnt(2, 4, 5, 80);
        for (int i = 0; i < 20; i++) mod.tick(game);
        // The new one can be there a moment before the old one is gone.
        tnt(3, 1.5, 6, 80);
        tnt(4, 30, 6, 80);
        mod.tick(game);
        assertEquals(List.of("4.0 s", "4.0 s"), draw(mod).texts, "the new ones wait until it is clear what lit them");
        game.tnt.remove(0);
        mod.tick(game);
        assertEquals(1, draw(mod).texts.stream().filter("soon"::equals).count());
        for (int i = 0; i < 5; i++) mod.tick(game);
        assertEquals(3, draw(mod).texts.size());
        tnt(5, 1, 5, 80);
        mod.tick(game);
        assertEquals(1, draw(mod).texts.stream().filter("soon"::equals).count(), "one lit later is a new one");
    }
}
