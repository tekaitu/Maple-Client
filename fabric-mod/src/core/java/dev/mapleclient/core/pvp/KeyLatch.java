package dev.mapleclient.core.pvp;

/** Holds a key down from one press to the next, for game versions that have no such option of their own. */
public final class KeyLatch {
    private boolean held;

    /** Call once per tick with the number of times the key went down since the last call. */
    public void update(boolean enabled, int presses) {
        if (!enabled) held = false;
        else if ((presses & 1) == 1) held = !held;
    }

    public boolean held() { return held; }
    public void release() { held = false; }
}
