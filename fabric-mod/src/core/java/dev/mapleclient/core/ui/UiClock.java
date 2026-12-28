package dev.mapleclient.core.ui;

/**
 * Real seconds between UI frames. Minecraft hands screens a delta measured in game ticks, which is neither seconds nor the same
 * unit on every version, so every adapter times its UI animation with this clock instead.
 */
public final class UiClock {
    /** Longest step reported after a stall, so an animation resumes instead of jumping to its end. */
    public static final float MAX_STEP_SECONDS = 0.1f;
    private long last;
    private boolean started;

    /** Seconds since the previous call; zero on the first call after construction or {@link #reset()}. */
    public float step(long nanoTime) {
        float seconds = started ? (nanoTime - last) / 1.0e9f : 0f;
        last = nanoTime;
        started = true;
        return Math.max(0f, Math.min(MAX_STEP_SECONDS, seconds));
    }

    public void reset() { started = false; }
}
