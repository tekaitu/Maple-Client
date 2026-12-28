package dev.mapleclient.core.hud;

import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.visual.ParticlesMod;
import dev.mapleclient.core.visual.ParticlesMod.Hit;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ParticlesModTest {
    private final TestContext game = new TestContext();
    private final ParticlesMod mod = new ParticlesMod();

    private void set(String key, String value) { ModSettings.set(game.config, mod.id(), ModSettings.find(mod.settings(), key), value); }

    @Test void offOrUntouchedNothingChanges() {
        set("blocks", "false");
        set("amount", "300");
        set("every", "Enchanted");
        assertFalse(mod.hidesBlocks(game.config));
        assertNull(mod.onAttack(game.config, 1, 0));
        assertEquals(1, mod.onGameHit(game.config, 1, Hit.CRITICAL, 0));
        ModSettings.reset(game.config, mod.id(), mod.settings());
        mod.setEnabled(game.config, true);
        assertFalse(mod.hidesBlocks(game.config) || mod.hidesExplosions(game.config) || mod.hidesMyBubbles(game.config));
        assertNull(mod.onAttack(game.config, 1, 0));
        assertEquals(1, mod.onGameHit(game.config, 1, Hit.CRITICAL, 0));
    }

    @Test void hitsShowMoreOrNone() {
        mod.setEnabled(game.config, true);
        set("amount", "300");
        assertEquals(3, mod.onGameHit(game.config, 1, Hit.CRITICAL, 0));
        set("amount", "0");
        assertEquals(0, mod.onGameHit(game.config, 1, Hit.ENCHANTED, 0));
        assertEquals(0, mod.times(game.config));
    }

    @Test void everyHitShowsItsParticlesOnce() {
        mod.setEnabled(game.config, true);
        set("every", "Enchanted");
        assertEquals(Hit.ENCHANTED, mod.onAttack(game.config, 7, 1000));
        assertNull(mod.onAttack(game.config, 7, 1100), "it can't be hurt again yet");
        assertEquals(1, mod.onGameHit(game.config, 7, Hit.CRITICAL, 1120), "the other kind is still the game's");
        assertEquals(1, mod.onGameHit(game.config, 8, Hit.ENCHANTED, 1130), "somebody else's hit");
        assertEquals(0, mod.onGameHit(game.config, 7, Hit.ENCHANTED, 1150), "the server reports the same hit");
        assertEquals(1, mod.onGameHit(game.config, 7, Hit.ENCHANTED, 1200));
        assertEquals(Hit.ENCHANTED, mod.onAttack(game.config, 9, 1210), "another target");
        assertEquals(1, mod.onGameHit(game.config, 9, Hit.ENCHANTED, 5000), "too late to be the same one");
    }

    @Test void eachKindCanBeHidden() {
        mod.setEnabled(game.config, true);
        set("blocks", "false");
        assertTrue(mod.hidesBlocks(game.config));
        assertFalse(mod.hidesExplosions(game.config));
        set("explosions", "false");
        set("bubbles", "false");
        assertTrue(mod.hidesExplosions(game.config) && mod.hidesMyBubbles(game.config));
    }
}
