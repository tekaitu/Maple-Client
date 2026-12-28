package dev.mapleclient.core.hud;

/**
 * Counts from the player's own ender pearl throw, for game versions without cooldowns, where only the server knows its rule. A throw
 * while the timer runs does not restart it: a server with a cooldown refuses that one.
 */
public final class PearlTimer {
    private long thrownAt;
    private boolean started;

    public void thrown(int cooldownSeconds, long nanos) {
        if (left(cooldownSeconds, nanos) > 0) return;
        thrownAt = nanos;
        started = true;
    }

    public void reset() { started = false; }

    /** Seconds left, 0 when a pearl can be thrown. */
    public float left(int cooldownSeconds, long nanos) {
        return started ? Math.max(0f, cooldownSeconds - (nanos - thrownAt) / 1e9f) : 0f;
    }
}
