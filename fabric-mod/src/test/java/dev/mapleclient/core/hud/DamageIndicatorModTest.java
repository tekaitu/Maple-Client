package dev.mapleclient.core.hud;

import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.visual.DamageIndicatorMod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DamageIndicatorModTest {
    private final TestContext game = new TestContext();
    private final DamageIndicatorMod mod = new DamageIndicatorMod();

    @BeforeEach void on() {
        assertFalse(mod.enabled(game.config));
        mod.setEnabled(game.config, true);
    }

    private void set(String key, String value) { ModSettings.set(game.config, mod.id(), ModSettings.find(mod.settings(), key), value); }
    private void health(int id, double health) { game.living.put(id, new double[] {0, 1.6, 3, health}); }
    private TestContext.Rec draw(long millis) {
        TestContext.Rec out = new TestContext.Rec();
        mod.draw(out, game, millis);
        assertEquals(0, out.depth);
        return out;
    }

    @Test void aHitShowsTheLostHealthOnceItIsReported() {
        health(1, 20);
        mod.attacked(game, 1, 0);
        mod.tick(game, 50);
        assertTrue(draw(50).texts.isEmpty());
        health(1, 13);
        mod.tick(game, 100);
        assertEquals(List.of("3.5"), draw(100).texts);
        set("unit", "Health points");
        assertEquals(List.of("7"), draw(110).texts);
        health(1, 10);
        mod.tick(game, 150);
        assertEquals(1, draw(150).texts.size(), "damage without a hit is somebody else's");
        assertTrue(draw(1100).texts.isEmpty(), "it goes away");
    }

    @Test void healthThatRisesOrComesTooLateIsNoDamage() {
        health(1, 10);
        mod.attacked(game, 1, 0);
        health(1, 12);
        mod.tick(game, 50);
        assertTrue(draw(50).texts.isEmpty());
        health(1, 9);
        mod.tick(game, 100);
        assertEquals(List.of("1.5"), draw(100).texts, "counted from the healed health");
        mod.attacked(game, 1, 5000);
        health(1, 5);
        mod.tick(game, 7000);
        assertTrue(draw(7000).texts.isEmpty());
    }

    @Test void everyTargetHasItsOwnNumber() {
        health(1, 20);
        health(2, 20);
        mod.attacked(game, 1, 0);
        mod.attacked(game, 2, 10);
        mod.attacked(game, 3, 20);
        health(1, 19);
        health(2, 5);
        mod.tick(game, 50);
        TestContext.Rec out = draw(50);
        assertEquals(List.of("7.5", "0.5"), out.texts);
        assertEquals(0xFFFF4B4B, out.textColors.get(0));
        set("colors", "My colour");
        set("color", "#123456");
        assertEquals(0xFF123456, draw(60).textColors.get(0));
        assertTrue(draw(900).textColors.get(0) >>> 24 < 0x80, "it fades");
        game.hidden = at -> true;
        assertTrue(draw(70).texts.isEmpty());
        game.hidden = at -> false;
        mod.setEnabled(game.config, false);
        assertTrue(draw(80).texts.isEmpty());
        mod.attacked(game, 1, 90);
        health(1, 1);
        mod.tick(game, 100);
        mod.setEnabled(game.config, true);
        assertTrue(draw(100).texts.isEmpty());
    }
}
