package dev.mapleclient.legacy.ui;

import dev.mapleclient.legacy.input.Keyboard;

/** Since 1.13 the game's numbers are GLFW's, as in Maple Core and Maple-UI. */
public final class LegacyKeys {
    private LegacyKeys() { }

    /** The number of this key, or -1 for one that GLFW has no name for. */
    static int toGlfw(int key) { return key >= Keyboard.KEY_SPACE && key < 1000 ? key : -1; }

    public static boolean isDown(int key) { return Keyboard.isKeyDown(key); }
}
