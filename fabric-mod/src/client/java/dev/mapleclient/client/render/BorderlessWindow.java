package dev.mapleclient.client.render;

/** What Borderless Fullscreen adds to the game's window. */
public interface BorderlessWindow {
    /** Whether the window covers the screen without a border now. */
    boolean maple$borderless();
    /** Changes a fullscreen game over after the mod was switched on or off. */
    void maple$refresh();
}
