package dev.mapleclient.core.visual;

/** The camera's own direction while it is free of the player's. Angles are in degrees, as the game uses them. */
public final class FreeLook {
    private boolean active, down;
    private float yaw, pitch;

    /**
     * Call once per tick. {@code allowed} is false when the module is off, a screen is open or there is no player.
     * Returns true when looking around has just started or stopped.
     */
    public boolean update(boolean allowed, boolean keyDown, boolean tap, float playerYaw, float playerPitch) {
        boolean pressed = keyDown && !down;
        down = keyDown;
        boolean wanted = allowed && (tap ? active != pressed : keyDown);
        if (wanted == active) return false;
        active = wanted;
        yaw = playerYaw;
        pitch = playerPitch;
        return true;
    }

    public void turn(float yawBy, float pitchBy) {
        yaw += yawBy;
        pitch = Math.max(-90f, Math.min(90f, pitch + pitchBy));
    }

    public boolean active() { return active; }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
}
