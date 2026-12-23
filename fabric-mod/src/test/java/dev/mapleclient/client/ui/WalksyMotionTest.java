package dev.mapleclient.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WalksyMotionTest {
    @Test void reducedMotionSettlesImmediately() {
        assertEquals(1f, WalksyMotion.approach(0f, 1f, 12f, 0f, true));
        assertEquals(0f, WalksyMotion.approach(0f, 1f, 12f, Float.NaN, false));
    }

    @Test void scrollRetargetsAndSettles() {
        var glide = new WalksyScrollGlide();
        float current = glide.step(0f, 100f, 18f, 0.03f);
        assertTrue(current > 0f && current < 100f);
        current = glide.step(current, 200f, 18f, 0.03f);
        assertTrue(current < 200f);
        assertEquals(200f, glide.step(current, 200f, 18f, 1f));
        assertEquals(0f, glide.step(200f, 0f, 0f, 0.01f));
    }
}
