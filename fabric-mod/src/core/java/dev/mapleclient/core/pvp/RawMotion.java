package dev.mapleclient.core.pvp;

/**
 * Chooses between the mouse's own movement and the movement the game measured. The two arrive at slightly different moments, so one
 * may be still while the other moves. Only when the mouse's own stays silent through a clear movement is it taken as lost, for
 * example after another mouse was plugged in; the game's movement is then used until the mouse is heard again.
 */
public final class RawMotion {
    /** How far the game's pointer may travel with nothing from the mouse. A lost mouse costs this much movement, once. */
    static final int PATIENCE = 60;

    private int x, y, unheard;
    private boolean lost;

    /** One frame's movement from both. Read the result with {@link #x} and {@link #y}. */
    public void update(int rawX, int rawY, int gameX, int gameY) {
        if (rawX != 0 || rawY != 0) {
            unheard = 0;
            lost = false;
        } else if (!lost) {
            unheard += Math.abs(gameX) + Math.abs(gameY);
            lost = unheard > PATIENCE;
        }
        x = lost ? gameX : rawX;
        y = lost ? gameY : rawY;
    }

    public int x() { return x; }
    public int y() { return y; }
    /** Whether the mouse has gone silent and the game's own movement is in use. */
    public boolean lost() { return lost; }

    public void reset() {
        x = y = unheard = 0;
        lost = false;
    }
}
