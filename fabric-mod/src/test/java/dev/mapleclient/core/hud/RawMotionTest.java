package dev.mapleclient.core.hud;

import dev.mapleclient.core.pvp.RawMotion;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RawMotionTest {
    private final RawMotion motion = new RawMotion();

    private void frame(int rawX, int rawY, int gameX, int gameY) { motion.update(rawX, rawY, gameX, gameY); }

    @Test void usesTheMouseAndNotTheAcceleratedPointer() {
        frame(5, -3, 14, -9);
        assertEquals(5, motion.x());
        assertEquals(-3, motion.y());
    }

    @Test void aFrameWithoutNewsFromTheMouseDoesNotMove() {
        for (int i = 0; i < 100; i++) {
            frame(0, 0, 20, 0);
            assertEquals(0, motion.x(), "the same movement would count twice");
            frame(20, 0, 0, 0);
            assertEquals(20, motion.x());
        }
        assertFalse(motion.lost());
    }

    @Test void aSilentMouseHandsOverToTheGameUntilItIsHeardAgain() {
        for (int i = 0; i < 7; i++) frame(0, 0, 10, 0);
        assertTrue(motion.lost());
        assertEquals(10, motion.x());
        frame(0, 0, 0, 4);
        assertEquals(4, motion.y());
        frame(6, 0, 9, 0);
        assertFalse(motion.lost());
        assertEquals(6, motion.x());
    }

    @Test void restingIsNotSilence() {
        for (int i = 0; i < 1000; i++) frame(0, 0, 0, 0);
        assertFalse(motion.lost());
    }

    @Test void resetForgetsAnUnfinishedSilence() {
        frame(0, 0, 50, 0);
        motion.reset();
        frame(0, 0, 50, 0);
        assertFalse(motion.lost());
    }
}
