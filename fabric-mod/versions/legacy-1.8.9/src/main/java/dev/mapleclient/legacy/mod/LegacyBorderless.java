package dev.mapleclient.legacy.mod;

import org.lwjgl.LWJGLException;
import org.lwjgl.opengl.Display;

/** Borderless Fullscreen: a window without a border that covers the screen. LWJGL reads the border setting whenever it opens the window anew. */
public final class LegacyBorderless {
    private static final String NO_BORDER = "org.lwjgl.opengl.Window.undecorated";
    private static boolean active;
    private static int x, y;

    private LegacyBorderless() { }

    public static boolean active() { return active; }

    public static void enter() throws LWJGLException {
        x = Display.getX();
        y = Display.getY();
        active = true;
        System.setProperty(NO_BORDER, "true");
        Display.setResizable(false);
        Display.setLocation(0, 0);
        Display.setDisplayMode(Display.getDesktopDisplayMode());
    }

    /** Call this before the game opens its usual window again. */
    public static void leave() {
        active = false;
        System.clearProperty(NO_BORDER);
        Display.setLocation(x, y);
        Display.setResizable(true);
    }
}
