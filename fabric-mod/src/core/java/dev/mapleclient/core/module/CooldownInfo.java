package dev.mapleclient.core.module;

/** An item that can't be used yet. Immutable. {@code stack} is a game item to draw. */
public final class CooldownInfo {
    private final Object stack;
    private final float seconds, left;

    /** @param left what remains of the whole cooldown, from 1 down to 0 */
    public CooldownInfo(Object stack, float seconds, float left) { this.stack = stack; this.seconds = seconds; this.left = left; }

    public Object stack() { return stack; }
    public float seconds() { return seconds; }
    public float left() { return left; }

    /**
     * From how much is left now and one tick later, for games that tell only the part that is left. The difference is one tick's
     * share of the whole, so it gives the time as well.
     */
    public static CooldownInfo fromParts(Object stack, float now, float nextTick) {
        float ticks = nextTick > 0 && nextTick < now ? now / (now - nextTick) : 1;
        return new CooldownInfo(stack, ticks / 20f, now);
    }
}
