package dev.mapleclient.client.ui;

import dev.mapleclient.core.anim.Anim;

/** Movement in Maple's own menus. With "Animations" off everything is at its end at once. The setting is read by {@link Look#refresh}. */
public final class Motion {
    private Motion() { }

    public static boolean off() { return !Look.CURRENT.animations; }

    /** {@link Anim#approach}, or straight to the target. */
    public static float approach(float current, float target, float seconds, float rate) {
        return off() ? target : Anim.approach(current, target, seconds, rate);
    }

    /** The speed of a {@link WalksyScrollGlide}; 0 makes it jump. */
    public static float rate(float authored) { return off() ? 0f : authored; }

    /** How far a transition that began at {@code startedAt} (nanoseconds) has come, from 0 to 1. */
    public static float progress(long startedAt, float milliseconds) {
        return off() ? 1f : Math.max(0f, Math.min(1f, (System.nanoTime() - startedAt) / (milliseconds * 1e6f)));
    }
}
