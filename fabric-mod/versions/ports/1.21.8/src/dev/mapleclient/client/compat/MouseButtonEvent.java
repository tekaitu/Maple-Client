package dev.mapleclient.client.compat;

import dev.mapleclient.client.render.McInput;

/** What 1.21.9 calls a MouseButtonEvent. */
public record MouseButtonEvent(double x, double y, int button) {
    private static final long DOUBLE_CLICK = 250_000_000L;
    private static long last;
    private static int lastButton = -1;

    public int modifiers() { return McInput.INSTANCE.modifiers(); }

    /** Whether this click follows one with the same button closely enough. To be asked once for each click. */
    public boolean isDouble() {
        long now = System.nanoTime();
        boolean twice = button == lastButton && now - last < DOUBLE_CLICK;
        last = now;
        lastButton = twice ? -1 : button;
        return twice;
    }
}
